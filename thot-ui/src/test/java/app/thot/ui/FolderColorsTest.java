package app.thot.ui;

import app.thot.ui.theme.FolderColors;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderColorsTest {

    @Test
    void rootHasNoColour() {
        assertEquals("", FolderColors.top("  "));
        assertEquals("folder-none", FolderColors.styleClass("", Map.of()));
        assertTrue(FolderColors.assign(List.of("", "  ")).isEmpty());
    }

    @Test
    void subfoldersShareTheTopLevelColour() {
        Map<String, Integer> map = FolderColors.assign(List.of("viaggi", "lavoro"));
        String top = FolderColors.styleClass("viaggi", map);
        assertEquals(top, FolderColors.styleClass("viaggi/egitto", map));
        assertEquals(top, FolderColors.styleClass("viaggi\\egitto\\luxor", map));
        assertEquals("viaggi", FolderColors.top("viaggi\\egitto\\luxor"));
    }

    @Test
    void fiveFoldersGetFiveDistinctColours() {
        List<String> names = List.of("viaggi", "lavoro", "casa", "letture", "idee");
        Map<String, Integer> map = FolderColors.assign(names);
        assertEquals(5, Set.copyOf(map.values()).size());
        assertTrue(map.values().stream().allMatch(i -> i >= 0 && i <= 5));
        assertEquals(map, FolderColors.assign(List.of("idee", "letture", "casa", "lavoro", "viaggi", "casa")));
    }

    @Test
    void sevenFoldersUseAllSixColours() {
        Map<String, Integer> map = FolderColors.assign(
                List.of("a", "b", "c", "d", "e", "f", "g").stream().map(s -> s + "x").collect(Collectors.toList()));
        assertEquals(7, map.size());
        assertEquals(6, Set.copyOf(map.values()).size());
    }

    @Test
    void namesThatDifferOnlyInCaseShareOneSlot() {
        Map<String, Integer> map = FolderColors.assign(List.of("Viaggi", "viaggi", "casa"));
        assertEquals(2, map.size());
        assertEquals(FolderColors.styleClass("Viaggi/x", map), FolderColors.styleClass("viaggi", map));
    }
}
