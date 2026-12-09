package app.thot.ui;

import app.thot.finance.Category;
import app.thot.ui.theme.CategoryColors;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CategoryColorsTest {

    private static List<Category> categories() {
        List<Category> list = new ArrayList<>();
        String[] names = {"Casa", "Spesa", "Trasporti", "Salute", "Svago", "Abbonamenti", "Stipendio", "Altro"};
        for (int i = 0; i < names.length; i++) list.add(new Category(UUID.randomUUID().toString(), names[i], "", "", i, false));
        list.add(new Category(UUID.randomUUID().toString(), "Palestra", "", "", 8, false));
        return list;
    }

    @Test
    void sixNamesInTheViewGetSixDistinctColours() {
        List<String> view = List.of("Altro", "Svago", "Casa", "Palestra", "Salute", "Spesa");
        Map<String, Integer> map = CategoryColors.assign(categories(), view);
        assertEquals(6, new HashSet<>(map.values()).size());
        assertEquals(0, CategoryColors.index(map, "Casa"));
        assertEquals(1, CategoryColors.index(map, " spesa "));
    }

    @Test
    void orderFollowsTheCategoryOrderNotTheOrderOfTheInput() {
        Map<String, Integer> a = CategoryColors.assign(categories(), List.of("Svago", "Casa", "Palestra"));
        Map<String, Integer> b = CategoryColors.assign(categories(), List.of("Palestra", "Casa", "Svago"));
        assertEquals(a, b);
        assertEquals(0, CategoryColors.index(a, "Casa"));
        assertEquals(1, CategoryColors.index(a, "Svago"));
        assertEquals(2, CategoryColors.index(a, "Palestra"));
    }

    @Test
    void unknownNamesAndNoCategoryComeLast() {
        Map<String, Integer> map = CategoryColors.assign(categories(), List.of("", "Zeta", "Casa", "Alfa"));
        assertEquals(0, CategoryColors.index(map, "Casa"));
        assertEquals(1, CategoryColors.index(map, "Alfa"));
        assertEquals(2, CategoryColors.index(map, "Zeta"));
        assertEquals(3, CategoryColors.index(map, null));
    }

    @Test
    void aSeventhNameWraps() {
        Map<String, Integer> map = CategoryColors.assign(categories(),
                List.of("Casa", "Spesa", "Trasporti", "Salute", "Svago", "Abbonamenti", "Stipendio"));
        assertEquals(0, CategoryColors.index(map, "Stipendio"));
    }

    @Test
    void anActiveCategoryBeatsAnEarlierArchivedOneOfTheSameName() {
        List<Category> list = new ArrayList<>();
        list.add(new Category(UUID.randomUUID().toString(), "Svago", "", "", 0, true));
        list.add(new Category(UUID.randomUUID().toString(), "Casa", "", "", 1, false));
        list.add(new Category(UUID.randomUUID().toString(), "Svago", "", "", 2, false));
        Map<String, Integer> map = CategoryColors.assign(list, List.of("Svago", "Casa"));
        assertEquals(0, CategoryColors.index(map, "Casa"), "Svago counts with its active order 2");
        assertEquals(1, CategoryColors.index(map, "Svago"));
    }
}
