package app.thot.ui.app;

import javafx.scene.Node;

/** One task-focused page. Screens keep their own state across breakpoint changes. */
public interface Screen {

    Node node();

    String title();

    default void onShown() {}

    /** Shown on the desktop beside the screen just navigated to: it must not take the focus. */
    default void onShownBeside() { onShown(); }

    default void onHidden() {}

    default boolean showNavigation(Breakpoint breakpoint) { return true; }

    default void onBreakpointChanged(Breakpoint breakpoint) {}

    default void dispose() {}
}
