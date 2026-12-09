package app.thot.platform;

import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

/** Native desktop file choosers. Unsupported on touch-only platforms. */
public final class FileDialogs {

    private FileDialogs() {}

    public static Path chooseDirectory(Window owner, String title, String initial) {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(title);
        if (initial != null && !initial.isBlank()) {
            File file = new File(initial);
            if (file.isDirectory()) chooser.setInitialDirectory(file);
        }
        File selected = chooser.showDialog(owner);
        return selected == null ? null : selected.toPath();
    }

    public static Path chooseSaveFile(Window owner, String title, String fileName, List<FileChooser.ExtensionFilter> filters) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        if (fileName != null && !fileName.isBlank()) chooser.setInitialFileName(fileName);
        if (filters != null) chooser.getExtensionFilters().addAll(filters);
        File selected = chooser.showSaveDialog(owner);
        return selected == null ? null : selected.toPath();
    }

    public static Path chooseOpenFile(Window owner, String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        File selected = chooser.showOpenDialog(owner);
        return selected == null ? null : selected.toPath();
    }
}
