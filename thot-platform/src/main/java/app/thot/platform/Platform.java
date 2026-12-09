package app.thot.platform;

/** Runtime capabilities shared by the desktop and mobile launchers. */
public final class Platform {

    private Platform() {}

    /** True in the Gluon mobile launcher and its host simulator. */
    public static boolean isMobile() {
        return Boolean.getBoolean("thot.mobile");
    }

    /**
     * Desktop file choosers are not available on touch-only platforms. The UI
     * checks this before showing any control that would open one.
     */
    public static boolean hasDesktopFileChooser() {
        return !isMobile();
    }
}
