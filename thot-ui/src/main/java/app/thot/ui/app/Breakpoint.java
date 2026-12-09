package app.thot.ui.app;

/** Layout breakpoints in device-independent pixels. */
public enum Breakpoint {
    PHONE(0), TABLET(600), DESKTOP(1025);

    private final double minWidth;

    Breakpoint(double minWidth) {
        this.minWidth = minWidth;
    }

    public double minWidth() { return minWidth; }

    public static Breakpoint of(double width) {
        if (width >= DESKTOP.minWidth) return DESKTOP;
        if (width >= TABLET.minWidth) return TABLET;
        return PHONE;
    }

}
