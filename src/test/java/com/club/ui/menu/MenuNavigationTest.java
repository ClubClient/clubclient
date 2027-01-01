package com.club.ui.menu;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.club.ui.menu.MenuNavigation.*;
import static org.junit.jupiter.api.Assertions.*;

class MenuNavigationTest {
    private static final String CATEGORY = "filter/HUD";
    private static final List<String> CARDS = List.of("name/Armor", "name/FPS", "name/Status Effects");

    @Test void firstTabReachesACardAndEveryRowHasOneStopInBothDirections() {
        var ids = List.of("name/Armor", "arrow/Armor", "toggle/Armor", "name/FPS", "arrow/FPS",
                "toggle/FPS", "name/Status Effects", "catalog/inspect");
        var cards = ids.stream().filter(MenuNavigation::tabStop).toList();
        assertEquals(CARDS, cards);
        var stops = order(Page.CATALOGUE, CATEGORY, false, cards, List.of());
        assertEquals("name/Armor", next(stops, null, 1));
        assertEquals("exit", next(stops, null, -1));
        assertEquals(CATEGORY, next(stops, "name/Armor", -1));
        assertEquals("search", next(stops, CATEGORY, -1));
        assertEquals("name/FPS", next(stops, anchor("toggle/Armor"), 1));
        assertEquals("name/Armor", next(stops, anchor("arrow/FPS"), -1));
        assertReversible(stops);
    }

    @Test void tabFromSearchGoesStraightToResultsIncludingTheEmptyState() {
        var matches = order(Page.CATALOGUE, CATEGORY, true, CARDS, List.of());
        assertEquals("name/Armor", next(matches, "search", 1));
        assertEquals("search", next(matches, "name/Armor", -1));
        var missing = order(Page.CATALOGUE, CATEGORY, true, List.of("catalog/show-all"), List.of());
        assertEquals("catalog/show-all", next(missing, "search", 1));
        assertEquals("catalog/show-all", next(missing, null, 1));
        assertReversible(missing);
    }

    @Test void popoverNeverVisitsTheBackgroundEvenWithAllActionsDisabled() {
        var stops = order(Page.POPOVER, CATEGORY, true, CARDS, List.of("details/enabled", "inline/action"));
        assertEquals(List.of("details/enabled", "inline/action", "popup/close"), stops);
        assertEquals("popup/close", next(stops, "details/enabled", -1));
        assertEquals("details/enabled", next(stops, "popup/close", 1));
        var locked = order(Page.POPOVER, CATEGORY, false, CARDS, List.of());
        assertEquals("popup/close", next(locked, null, 1));
        assertReversible(locked);
    }

    @Test void detailPageStartsAtItsFirstControlAndRestoresDisappearingActions() {
        var settings = List.of("details/key", "setting/Type", "setting/Scale");
        var stops = order(Page.DETAILS, CATEGORY, true, CARDS, settings);
        assertEquals("details/key", next(stops, null, 1));
        assertEquals("back", next(stops, "details/key", -1));
        assertEquals("setting/Type", restore(stops, "setting/Type/2"));
        assertEquals("details/key", restore(stops, "details/clear-key"));
        assertEquals("setting/Scale", next(stops, restore(stops, "setting/Type/2"), 1));
        assertReversible(stops);
    }

    @Test void particleSearchSkipsGroupsUntilAfterTheResults() {
        var groups = List.of("particles/all", "particles/group/COMBAT");
        var matches = List.of("particles/results", "particle/minecraft:crit");
        var full = order(Page.PARTICLES, CATEGORY, false, groups, matches);
        var search = order(Page.PARTICLES, CATEGORY, true, groups, matches);
        assertEquals("particles/all", next(full, "search", 1));
        assertEquals("particles/results", next(search, "search", 1));
        assertEquals("particles/results", restore(search, "particles/undo"));
        assertReversible(full);
        assertReversible(search);
    }

    @Test void shiftShortcutClosesOnlyOnItsOwnRelease() {
        var tap = new ShiftTap();
        int shift = 344, tab = 258;
        assertFalse(tap.release(shift));
        tap.press(shift, true);
        tap.press(tab, false);
        assertFalse(tap.release(tab));
        assertFalse(tap.release(shift));
        tap.press(shift, true);
        tap.cancel();
        assertFalse(tap.release(shift));
        tap.press(shift, true);
        assertTrue(tap.release(shift));
        assertFalse(tap.release(shift));
    }

    @Test void fractionalScrollCannotSnapTheFocusedRowOutOfView() {
        assertEquals(0f, MenuList.revealOffset(.7f, 1, 28, 62, 93, 31));
        for (int row = 0; row < 5; row++) {
            float top = 31 * row + 1;
            for (float offset : new float[]{0, .7f, 16, 32, 54.2f, 93}) {
                float moved = MenuList.revealOffset(offset, top, 28, 62, 93, 31);
                assertEquals(0f, moved % 31);
                assertTrue(top >= moved && top + 28 <= moved + 62);
            }
        }
        assertEquals(32f, MenuList.revealOffset(75, 32, 31, 45, 80, 0));
    }

    private static void assertReversible(List<String> stops) {
        for (String id : stops) {
            assertEquals(id, next(stops, next(stops, id, 1), -1));
            assertEquals(id, next(stops, next(stops, id, -1), 1));
        }
    }
}
