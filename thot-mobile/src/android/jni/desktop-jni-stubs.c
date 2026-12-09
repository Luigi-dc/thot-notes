/*
 * Thot: stubs for desktop-only JNI symbols pulled in by AWT/ImageIO/PDFBox.
 *
 * The Android native image is linked with the JDK's static AWT/ImageIO code
 * because PDFBox (desktop PDF reports) is on the classpath.  AWT cannot run on
 * Android, but the linker still requires every Java_* entry point and every
 * JNI_OnLoad_* symbol referenced by those static libraries.  Substrate's
 * Android dummy.c only covers a few JDK networking symbols, so the APK failed
 * at startup with:
 *
 *   UnsatisfiedLinkError: cannot locate symbol "JNI_OnLoad_fontmanager"
 *
 * These definitions are never called: MathRenderer hides JLaTeXMath/AWT from
 * native-image analysis, and the Android UI never touches AWT.  They only
 * satisfy the ELF linker.  The list is the exact set of unresolved desktop
 * symbols reported by llvm-nm on libsubstrate.so for the GluonFX 1.0.22 /
 * Substrate 0.0.61 toolchain.
 *
 * Upstream context: gluonhq/substrate#1261, #1308, PR #1000.  The packaging
 * script appends this file to Substrate's native/android/c/dummy.c and puts
 * the patched jar back into the local Maven repository.
 */

#include <jni.h>

/* Libraries that only exist on desktop JDKs.  Returning the JNI version is
 * harmless even though no Java code loads these libraries on Android. */
JNIEXPORT jint JNICALL JNI_OnLoad_fontmanager(JavaVM *vm, void *reserved) {
    (void) vm;
    (void) reserved;
    return JNI_VERSION_1_6;
}

JNIEXPORT jint JNICALL JNI_OnLoad_javajpeg(JavaVM *vm, void *reserved) {
    (void) vm;
    (void) reserved;
    return JNI_VERSION_1_6;
}

JNIEXPORT jint JNICALL JNI_OnLoad_lcms(JavaVM *vm, void *reserved) {
    (void) vm;
    (void) reserved;
    return JNI_VERSION_1_6;
}

/* ImageIO JPEG native entry points (libjavajpeg). */
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_clearNativeReadAbortFlag(void) {}
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_disposeReader(void) {}
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_initJPEGImageReader(void) {}
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_initReaderIDs(void) {}
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_readImage(void) {}
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_readImageHeader(void) {}
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_resetLibraryState(void) {}
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_resetReader(void) {}
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_setOutColorSpace(void) {}
JNIEXPORT void JNICALL Java_com_sun_imageio_plugins_jpeg_JPEGImageReader_setSource(void) {}

/* java.awt.image / sun.awt.image native entry points. */
JNIEXPORT void JNICALL Java_java_awt_image_BufferedImage_initIDs(void) {}
JNIEXPORT void JNICALL Java_java_awt_image_ColorModel_initIDs(void) {}
JNIEXPORT void JNICALL Java_java_awt_image_IndexColorModel_initIDs(void) {}
JNIEXPORT void JNICALL Java_java_awt_image_Raster_initIDs(void) {}
JNIEXPORT void JNICALL Java_java_awt_image_SampleModel_initIDs(void) {}
JNIEXPORT void JNICALL Java_java_awt_image_SinglePixelPackedSampleModel_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_awt_image_BufImgSurfaceData_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_awt_image_BufImgSurfaceData_initRaster(void) {}
JNIEXPORT void JNICALL Java_sun_awt_image_ByteComponentRaster_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_awt_image_BytePackedRaster_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_awt_image_IntegerComponentRaster_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_awt_image_ShortComponentRaster_initIDs(void) {}

/* LittleCMS (sun.java2d.cmm.lcms) native entry points. */
JNIEXPORT void JNICALL Java_sun_java2d_cmm_lcms_LCMS_colorConvert(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_cmm_lcms_LCMS_createNativeTransform(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_cmm_lcms_LCMS_getProfileID(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_cmm_lcms_LCMS_getTagNative(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_cmm_lcms_LCMS_initLCMS(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_cmm_lcms_LCMS_loadProfileNative(void) {}

/* Java2D disposer, loops and pipe native entry points. */
JNIEXPORT void JNICALL Java_sun_java2d_Disposer_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_loops_Blit_Blit(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_loops_GraphicsPrimitiveMgr_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_loops_GraphicsPrimitiveMgr_registerNativeLoops(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_loops_MaskBlit_MaskBlit(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_pipe_Region_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_pipe_ShapeSpanIterator_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_pipe_SpanClipRenderer_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_SurfaceData_initIDs(void) {}
JNIEXPORT void JNICALL Java_sun_java2d_SurfaceData_isOpaqueGray(void) {}
