package app.thot.ui.app;

import javafx.scene.Node;
import javafx.scene.control.ScrollPane;

/** Scrolls the page a field is in just enough to show it, and a little around it. */
public final class FieldReveal {
    private static final double MARGIN = 16;

    private FieldReveal() {}

    public static void reveal(Node field) {
        for (Node parent = field.getParent(); parent != null; parent = parent.getParent()) {
            if (!(parent instanceof ScrollPane pane) || pane.getContent() == null) continue;
            Node content = pane.getContent();
            double range = content.getLayoutBounds().getHeight() - pane.getViewportBounds().getHeight();
            if (range <= 0) continue;
            var bounds = content.sceneToLocal(field.localToScene(field.getLayoutBounds()));
            double view = pane.getViewportBounds().getHeight();
            double span = pane.getVmax() - pane.getVmin();
            double offset = (pane.getVvalue() - pane.getVmin()) / span * range;
            if (bounds.getMaxY() + MARGIN > offset + view) offset = bounds.getMaxY() + MARGIN - view;
            if (bounds.getMinY() - MARGIN < offset) offset = bounds.getMinY() - MARGIN;
            pane.setVvalue(pane.getVmin() + Math.max(0, Math.min(range, offset)) / range * span);
            return;
        }
    }
}
