package com.club.modules.alerts;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WearTrackerTest {
    @Test void newMetadataAtTheBoundaryIsAReplacement() {
        var tracker = new WearTracker(java.util.Objects::equals);
        Object type = new Object();
        assertFalse(tracker.observe(0, 0, type, "named", 100, 89));
        assertFalse(tracker.observe(0, 0, type, "enchanted", 100, 90));
        assertFalse(tracker.observe(0, 0, type, "enchanted", 100, 89));
        assertTrue(tracker.observe(0, 0, type, new String("enchanted"), 100, 90));
        tracker.clear();
        assertFalse(tracker.observe(0, 0, type, "enchanted", 100, 91));
    }

    @Test void comparisonOnlyRunsForASynchronizedThresholdCrossing() {
        var tracker = new WearTracker((before, after) -> fail("unexpected component copy"));
        Object type = new Object(), stack = new Object();
        assertFalse(tracker.observe(0, 0, type, new Object(), 100, 88));
        assertFalse(tracker.observe(0, 0, type, stack, 100, 89));
        assertTrue(tracker.observe(0, 0, type, stack, 100, 90));
        assertFalse(tracker.observe(0, 0, type, new Object(), 100, 91));
    }

    @Test void freshStackOfSameTypeCannotFakeALargeWearJump() {
        var t = new WearTracker((before, after) -> true);
        Object type = new Object(), first = new Object(), second = new Object();
        assertFalse(t.observe(4, 1, type, first, 100, 1));
        assertFalse(t.observe(4, 1, type, second, 100, 95));
        assertFalse(t.observe(4, 1, type, first, 100, 89));
        assertTrue(t.observe(4, 1, type, second, 100, 90));
        assertFalse(t.observe(4, 1, type, second, 100, 70));
        assertTrue(t.observe(4, 1, type, second, 100, 91));
    }

    @Test void displayedPercentAgreesWithAlertThreshold() {
        for (int max = 1; max < 2100; max++)
            for (int remaining : new int[]{max / 10, max / 10 + 1, max})
                assertEquals(remaining <= max / 10,
                    com.club.ui.hud.ArmorReadout.percent(remaining, max) <= 10);
    }

    @Test void noDelayedRepeatAfterCrossingTenPercent() {
        var tracker = new WearTracker((before, after) -> true);
        Object item = new Object();
        assertFalse(tracker.observe(0, 0, item, 100, 89));
        assertTrue(tracker.observe(0, 0, item, 100, 90));
        for (int tick = 0; tick < 80; tick++)
            assertFalse(tracker.observe(0, 0, item, 100, Math.min(99, 90 + tick)));
    }

    @Test void eachSlotCrossesOnceAndCanBeRepaired() {
        var tracker = new WearTracker((before, after) -> true);
        Object item = new Object();
        for (int slot = 0; slot < 6; slot++) {
            assertFalse(tracker.observe(slot, 3, item, 101, 90));
            assertTrue(tracker.observe(slot, 3, item, 101, 91));
            assertFalse(tracker.observe(slot, 3, item, 101, 91));
            assertFalse(tracker.observe(slot, 3, item, 101, 99));
            assertFalse(tracker.observe(slot, 3, item, 101, 0));
            assertTrue(tracker.observe(slot, 3, item, 101, 93));
        }
    }

    @Test void loadingAndSwitchingItemsAreSilent() {
        var tracker = new WearTracker((before, after) -> true);
        Object item = new Object();
        assertFalse(tracker.observe(4, 1, item, 100, 89));
        assertFalse(tracker.observe(4, 2, item, 100, 90));
        assertFalse(tracker.observe(4, 2, item, 100, 10));
        assertFalse(tracker.observe(4, 2, new Object(), 100, 90));
        assertFalse(tracker.observe(4, 2, null, 0, -1));
        assertFalse(tracker.observe(4, 2, item, 100, 91));
        assertFalse(tracker.observe(4, 2, item, 100, 80));
        tracker.clear();
        assertFalse(tracker.observe(4, 2, item, 100, 90));
        assertFalse(tracker.observe(4, 2, item, 120, 115));
    }
}
