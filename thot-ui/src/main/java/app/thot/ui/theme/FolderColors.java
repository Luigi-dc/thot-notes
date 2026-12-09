package app.thot.ui.theme;

import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Which of the {@link Palette#COUNT} colours a note's folder gets. The colour belongs to the
 * top-level folder, so subfolders share their parent's colour. Colours are handed out over the
 * whole set of top-level folders, so up to six folders never share one.
 */
public final class FolderColors {

    private FolderColors() {
    }

    /** The first path segment of a folder key, stripped; empty for the vault root. */
    public static String top(String folderKey) {
        if (folderKey == null) return "";
        String s = folderKey.strip();
        int cut = 0;
        while (cut < s.length() && s.charAt(cut) != '/' && s.charAt(cut) != '\\') cut++;
        return s.substring(0, cut).strip();
    }

    /**
     * Gives each distinct top-level name (case-insensitive, keyed in lower case) a colour: names are taken in case-insensitive order, each
     * wanting the slot of its hash and moving on to the next free one if taken. Beyond six folders
     * the colours repeat. Adding a folder can therefore shift the colour of another.
     */
    public static Map<String, Integer> assign(Collection<String> topFolders) {
        TreeSet<String> names = new TreeSet<>();
        for (String name : topFolders) {
            if (name != null && !name.isBlank()) names.add(name.strip().toLowerCase(Locale.ROOT));
        }
        Map<String, Integer> result = new HashMap<>();
        boolean[] used = new boolean[Palette.COUNT];
        int taken = 0;
        for (String name : names) {
            int slot = Math.floorMod(name.hashCode(), Palette.COUNT);
            if (taken < Palette.COUNT) {
                while (used[slot]) slot = (slot + 1) % Palette.COUNT;
                used[slot] = true;
                taken++;
            }
            result.put(name, slot);
        }
        return result;
    }

    /**
     * The palette slot a note or folder shows, or -1 for none: the colour picked for it or the
     * nearest folder above it, else the automatic colour of its top-level folder.
     *
     * @param key       the note's or folder's vault-relative path
     * @param folderKey the folder it lives in (for a folder, the folder itself)
     */
    public static int slot(app.thot.core.vault.NoteColors picks, Map<String, Integer> assigned,
                           String key, String folderKey) {
        Integer picked = picks == null ? null : picks.resolve(key);
        if (picked != null) return picked;
        String top = top(folderKey);
        if (top.isEmpty()) return -1;
        Integer index = assigned.get(top.toLowerCase(Locale.ROOT));
        return index != null ? index : Math.floorMod(top.toLowerCase(Locale.ROOT).hashCode(), Palette.COUNT);
    }

    /** "folder-N" for a slot from {@link #slot}, "folder-none" for -1. */
    public static String styleClass(int slot) {
        return slot < 0 ? "folder-none" : "folder-" + slot;
    }

    /** The automatic colours of the top-level folders the notes live in. */
    public static Map<String, Integer> assign(java.util.List<app.thot.core.vault.NoteMeta> notes) {
        java.util.Set<String> tops = new java.util.HashSet<>();
        for (var note : notes) tops.add(top(note.folderKey()));
        return assign((Collection<String>) tops);
    }

    /** "folder-N" from an {@link #assign} map, or "folder-none" for the root. */
    public static String styleClass(String folderKey, Map<String, Integer> assigned) {
        String top = top(folderKey);
        if (top.isEmpty()) return "folder-none";
        Integer index = assigned.get(top.toLowerCase(Locale.ROOT));
        if (index == null) index = Math.floorMod(top.toLowerCase(Locale.ROOT).hashCode(), Palette.COUNT);
        return "folder-" + index;
    }
}
