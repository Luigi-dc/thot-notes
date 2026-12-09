package app.thot.ui.app;

import java.lang.management.ManagementFactory;

/** Dev-only timing marks: does nothing unless the JVM runs with -Dthot.timing=true. */
public final class StartupTiming {

    private static final boolean ON = Boolean.getBoolean("thot.timing");

    private StartupTiming() {}

    public static boolean enabled() {
        return ON;
    }

    /** Prints "thot.timing label ms" to stderr, the ms counted from the JVM start. */
    public static void mark(String label) {
        if (!ON) return;
        long ms = System.currentTimeMillis() - ManagementFactory.getRuntimeMXBean().getStartTime();
        System.err.println("thot.timing " + label + " " + ms);
    }
}
