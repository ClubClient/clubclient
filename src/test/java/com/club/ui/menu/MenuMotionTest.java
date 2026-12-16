package com.club.ui.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MenuMotionTest {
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
