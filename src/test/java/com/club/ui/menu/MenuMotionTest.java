package com.club.ui.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MenuMotionTest {
    @Test void rowCanReadChildHoverBeforeChildPaintsWithoutRetargetingIt() {
        var motion = new MenuMotion();
        String id = "arrow/Armor";
        motion.begin(0);
        assertEquals(0, motion.hoverValue(id));
        motion.hover(id, true);
        motion.begin(.04f);
        float rising = motion.hoverValue(id);
        assertTrue(rising > 0 && rising < 1);
        assertEquals(rising, motion.hover(id, true));
        motion.begin(.09f);
        assertEquals(1, motion.hoverValue(id));
        assertEquals(1, motion.hover(id, false));
        motion.begin(.13f);
        float falling = motion.hoverValue(id);
        assertTrue(falling > 0 && falling < 1);
        assertEquals(falling, motion.hover(id, false));
    }

    @Test void shortReversalReturnsQuicklyAndRepeatedReadsAreIdentical() {
        var motion = new MenuMotion();
        motion.begin(0);
        motion.position("switch/Armor", 0);
        motion.position("switch/Armor", 1);
        motion.begin(.03f);
        float current = motion.position("switch/Armor", 1);
        assertTrue(current > 0 && current < .25f);
        assertEquals(current, motion.position("switch/Armor", 0));
        assertEquals(current, motion.position("switch/Armor", 0));
        motion.begin(.12f);
        assertEquals(0, motion.position("switch/Armor", 0));
    }

    @Test void retargetingATabCarriesVelocityButDoesNotPassANearbyTarget() {
        var motion = new MenuMotion();
        motion.begin(0);
        motion.position("filterX", 0);
        motion.position("filterX", 80);
        motion.begin(.06f);
        float previous = motion.position("filterX", 80);
        float target = previous + 2;
        assertEquals(previous, motion.position("filterX", target));
        for (int step = 1; step <= 24; step++) {
            motion.begin(.06f + step * .01f);
            float value = motion.position("filterX", target);
            assertTrue(value >= previous && value <= target);
            previous = value;
        }
        assertEquals(target, previous);
    }

    @Test void aClippedRowDoesNotReturnWithAStaleHighlight() {
        var motion = new MenuMotion();
        motion.begin(0);
        motion.hover("row", true);
        motion.begin(.15f);
        assertEquals(1, motion.hover("row", true));
        motion.begin(.2f);
        motion.begin(.3f);
        assertEquals(0, motion.hoverValue("row"));
        assertEquals(0, motion.hover("row", false));
    }

    @Test void hoveringAgainAfterSkippingAFrameKeepsTheTransitionOnlyForTheActualTarget() {
        var motion = new MenuMotion();
        motion.begin(0);
        motion.hover("first", true);
        motion.hover("second", true);
        motion.begin(.02f);
        motion.begin(.04f);
        float progress = motion.hover("first", true);
        assertTrue(progress > 0 && progress < 1);
        assertEquals(0, motion.hover("second", false));
        motion.begin(.05f);
        motion.begin(.1f);
        assertEquals(1, motion.hover("first", true));
        assertEquals(0, motion.hover("second", true));
    }

    @Test void switchesAndTabsReverseFromTheirCurrentPositionWithoutJumping() {
        var motion = new MenuMotion();
        for (String id : new String[]{"switch/Armor", "filterX"}) {
            motion.begin(0);
            assertEquals(0, motion.position(id, 0));
            assertEquals(0, motion.position(id, 1));
            motion.begin(.1f);
            float mid = motion.position(id, 1);
            assertTrue(mid > .25f && mid < .75f);
            assertEquals(mid, motion.position(id, 0));
            motion.begin(.4f);
            assertEquals(0, motion.position(id, 0));
        }
    }

    @Test void hoverAndSwitchFinishWithoutResettingEachOther() {
        var motion = new MenuMotion();
        motion.begin(0);
        assertEquals(0, motion.hover("row", true));
        motion.begin(.05f);
        float mid = motion.hover("row", true);
        assertTrue(mid > 0 && mid < 1);
        assertEquals(1, motion.position("switch", 1));
        motion.begin(.06f);
        assertEquals(1, motion.position("switch", 0));
        motion.begin(.16f);
        assertEquals(1, motion.hover("row", true));
        float sliding = motion.position("switch", 0);
        assertTrue(sliding > 0 && sliding < 1);
        motion.begin(.29f);
        assertEquals(0, motion.position("switch", 0));
    }
}
