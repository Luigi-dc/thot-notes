package app.thot.ui.platform;

public final class AndroidKeyboard {

    private AndroidKeyboard() {}

    public static boolean isAvailable() {
        return ThotNative.isLoaded();
    }

    public static void restartInput() {
        // Through the file bridge: a JNI call from here never reaches MainActivity.
        AndroidFiles.endKeyboardComposition(false);
    }

    /** Through the file bridge, like {@link #restartInput()}. */
    public static void show() {
        AndroidFiles.showKeyboard();
    }

    public static void hide() {
        AndroidFiles.hideKeyboard();
    }

    private static native void nativeShow();
    private static native void nativeHide();
}
