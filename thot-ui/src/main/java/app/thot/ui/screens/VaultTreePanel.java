package app.thot.ui.screens;

import app.thot.core.vault.FolderEntry;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.nav.LineIcon;
import app.thot.ui.nav.Ui;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.feather.Feather;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The vault as a tree of folders, notes and other files. A folder is read only when
 * it is opened, so a large vault costs nothing up front. Changes are in VaultTreeActions.
 */
final class VaultTreePanel extends VBox {
    private static final Set<String> IMAGES = Set.of("png", "jpg", "jpeg", "gif", "webp", "bmp");
    private static final double INDENT = 18;

    private final AppContext context;
    private final AppShell shell;
    private final VaultTreeActions actions;
    private final VBox rows = new VBox();
    private final Label empty = new Label();
    /** Survives closing the panel and refreshing it. */
    private final Set<Path> expanded = new HashSet<>();

    VaultTreePanel(AppContext context, AppShell shell, Runnable close) {
        this.context = context;
        this.shell = shell;
        this.actions = new VaultTreeActions(context, shell, this);
        getStyleClass().add("vault-tree");
        setId("vault-tree");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button closeButton = Ui.iconButton(Feather.SIDEBAR, context.i18n().t("tree.close"), close);
        closeButton.setId("vault-tree-close");
        Button newFolder = Ui.iconButton(Feather.FOLDER_PLUS, context.i18n().t("tree.newFolder"), () -> actions.newFolder(null));
        newFolder.setId("vault-tree-new-folder");
        HBox header = new HBox(10, closeButton, spacer, newFolder);
        header.setMinWidth(0);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(18, 18, 10, 18));

        empty.setText(context.i18n().t("tree.empty"));
        empty.getStyleClass().add("caption");
        empty.setPadding(new Insets(8, 18, 8, 18));

        VBox content = new VBox(rows, empty);
        // Room after the last row for the floating button (see .has-fab in thot-style.css).
        content.getStyleClass().add("vault-tree-content");
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPannable(true);
        scroll.setMinWidth(0);
        scroll.getStyleClass().add("vault-tree-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().addAll(header, scroll);
    }

    /** Shows what a folder holds the next time the tree is read. */
    void expand(Path folder) {
        expanded.add(folder);
    }

    /** Keeps a renamed folder, and those inside it, open. */
    void folderRenamed(Path from, Path to) {
        Set<Path> moved = new HashSet<>();
        expanded.removeIf(path -> {
            if (!path.startsWith(from)) return false;
            moved.add(to.resolve(from.relativize(path)));
            return true;
        });
        expanded.addAll(moved);
    }

    void folderRemoved(Path folder) {
        expanded.removeIf(path -> path.startsWith(folder));
    }

    /** Rereads every open folder, keeping them open. */
    void refresh() {
        List<Node> nodes = new ArrayList<>();
        addEntries(nodes, null, 0);
        rows.getChildren().setAll(nodes);
        boolean none = nodes.isEmpty();
        empty.setVisible(none);
        empty.setManaged(none);
    }

    private void addEntries(List<Node> nodes, Path folder, int depth) {
        List<FolderEntry> entries;
        try {
            entries = context.vault().listFolder(folder);
        } catch (IOException | RuntimeException ex) {
            // A folder gone or unreadable shows as empty; the rest of the tree stays usable.
            expanded.remove(folder);
            return;
        }
        for (FolderEntry entry : entries) {
            nodes.add(row(entry, depth));
            if (entry.folder() && expanded.contains(entry.path())) addEntries(nodes, entry.path(), depth + 1);
        }
    }

    private Node row(FolderEntry entry, int depth) {
        Region chevron = entry.folder()
                ? Ui.icon(expanded.contains(entry.path()) ? Feather.CHEVRON_DOWN : Feather.CHEVRON_RIGHT, 16)
                : new Region();
        chevron.setMinWidth(16);
        chevron.setPrefWidth(16);
        Region icon = Ui.icon(iconOf(entry), 18, "tree-icon");
        Label name = new Label(displayName(entry));
        name.getStyleClass().add("tree-name");
        name.setMinWidth(0);
        name.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(name, Priority.ALWAYS);
        HBox row = new HBox(8, chevron, icon, name);
        if (actions.canChange(entry)) {
            Button more = Ui.iconButton(Feather.MORE_HORIZONTAL, context.i18n().t("a11y.more"), () -> actions.showMenu(entry));
            more.getStyleClass().add("subtle");
            more.setFocusTraversable(false);
            more.setMinWidth(Region.USE_PREF_SIZE);
            more.addEventHandler(MouseEvent.MOUSE_CLICKED, MouseEvent::consume);
            row.getChildren().add(more);
        }
        row.getStyleClass().add("tree-row");
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(0, 8, 0, 18 + depth * INDENT));
        row.setMinHeight(44);
        row.setUserData(depth);
        row.setAccessibleText(entry.name());
        // Only a tap: the same gesture that lifts the finger after scrolling must not open anything.
        row.addEventHandler(MouseEvent.MOUSE_CLICKED, event -> {
            if (!event.isStillSincePress()) return;
            if (entry.folder()) toggle(row, chevron, entry, depth);
            else open(entry);
            event.consume();
        });
        return row;
    }

    private void toggle(HBox row, Region chevron, FolderEntry entry, int depth) {
        int index = rows.getChildren().indexOf(row);
        if (expanded.remove(entry.path())) {
            LineIcon.set(chevron, Feather.CHEVRON_RIGHT);
            int next = index + 1;
            while (next < rows.getChildren().size() && (int) rows.getChildren().get(next).getUserData() > depth) {
                rows.getChildren().remove(next);
            }
        } else {
            expanded.add(entry.path());
            LineIcon.set(chevron, Feather.CHEVRON_DOWN);
            List<Node> nodes = new ArrayList<>();
            addEntries(nodes, entry.path(), depth + 1);
            rows.getChildren().addAll(index + 1, nodes);
        }
    }

    private void open(FolderEntry entry) {
        String extension = extension(entry.name());
        if (extension.equals("md")) {
            shell.openNote(entry.path(), null);
        } else if (IMAGES.contains(extension)) {
            shell.showImage(context.vault().resolve(entry.path()), entry.name());
        } else {
            shell.openExternal(context.vault().resolve(entry.path()).toUri().toString());
        }
    }

    private static Feather iconOf(FolderEntry entry) {
        if (entry.folder()) return Feather.FOLDER;
        String extension = extension(entry.name());
        if (extension.equals("md")) return Feather.FILE_TEXT;
        return IMAGES.contains(extension) ? Feather.IMAGE : Feather.FILE;
    }

    /** A note reads as its name; the extension only says something for other files. */
    private static String displayName(FolderEntry entry) {
        return !entry.folder() && extension(entry.name()).equals("md")
                ? entry.name().substring(0, entry.name().length() - 3)
                : entry.name();
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
