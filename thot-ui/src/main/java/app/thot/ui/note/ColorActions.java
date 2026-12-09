package app.thot.ui.note;

import app.thot.core.vault.NoteColors;
import app.thot.ui.app.AppContext;
import app.thot.ui.app.AppShell;
import app.thot.ui.overlay.ActionItem;
import app.thot.ui.theme.FolderColors;

import java.util.ArrayList;
import java.util.List;

/** The "Colour" action of a note or folder and the sheet of colours it opens. */
public final class ColorActions {

    private static final String[] NAMES = {"color.blue", "color.terracotta", "color.ochre", "color.mauve",
            "color.green", "color.sand"};

    private ColorActions() {}

    /**
     * The "Colour" item, shown with the dot the note or folder wears now.
     *
     * @param key       vault-relative path of the note or folder
     * @param folderKey the folder it lives in (for a folder, the folder itself)
     */
    public static ActionItem item(AppContext context, AppShell shell, String key, String folderKey, String title) {
        int now = FolderColors.slot(context.vault().colors(), FolderColors.assign(context.notes()), key, folderKey);
        return ActionItem.swatch(context.i18n().t("color.title"), now, () -> showSheet(context, shell, key, title));
    }

    private static void showSheet(AppContext context, AppShell shell, String key, String title) {
        List<ActionItem> choices = new ArrayList<>();
        for (int slot = 0; slot < NoteColors.SLOTS; slot++) {
            int chosen = slot;
            choices.add(ActionItem.swatch(context.i18n().t(NAMES[slot]), slot, () -> context.pickColor(key, chosen)));
        }
        choices.add(ActionItem.swatch(context.i18n().t("color.none"), -1, () -> context.pickColor(key, NoteColors.NONE)));
        if (context.vault().colors().get(key) != null) {
            choices.add(ActionItem.of(context.i18n().t("color.auto"), org.kordamp.ikonli.feather.Feather.REFRESH_CW,
                    () -> context.pickColor(key, null)));
        }
        shell.overlays().showActionSheet(context.i18n().f("color.sheetTitle", title), choices);
    }
}
