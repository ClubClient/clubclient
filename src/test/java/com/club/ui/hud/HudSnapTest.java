package com.club.ui.hud;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HudSnapTest {
    @Test void snapsToLeftMarginWithinThreshold() {
        HudSnap.Snap s = HudSnap.snapAxis(7, 50, 400);   // |7-4|=3 <= 6
        assertEquals(4, s.pos());
        assertEquals(4, s.guide());                       // guide at MARGIN
    }
    @Test void snapsToCenter() {
        HudSnap.Snap s = HudSnap.snapAxis(176, 50, 400);  // centered target = (400-50)/2 = 175
        assertEquals(175, s.pos());
        assertEquals(200, s.guide());                     // guide at screen/2
    }
    @Test void snapsToRightMargin() {
        HudSnap.Snap s = HudSnap.snapAxis(345, 50, 400);  // far target = 400-50-4 = 346
        assertEquals(346, s.pos());
        assertEquals(396, s.guide());                     // guide at screen-MARGIN
    }
    @Test void noSnapWhenFar() {
        HudSnap.Snap s = HudSnap.snapAxis(100, 50, 400);
        assertEquals(100, s.pos());
        assertEquals(HudSnap.NO_GUIDE, s.guide());
    }
    @Test void gridSnapRoundsToNearestStep() {
        assertEquals(16, HudSnap.snapToGrid(14, 8));
        assertEquals(16, HudSnap.snapToGrid(19, 8));
        assertEquals(-8, HudSnap.snapToGrid(-5, 8));
        assertEquals(13, HudSnap.snapToGrid(13, 0));      // step<=0 → unchanged
    }
    @Test void clampKeepsElementOnScreen() {
        assertEquals(0,   HudSnap.clampAxis(-10, 50, 400));
        assertEquals(350, HudSnap.clampAxis(999, 50, 400)); // screen-size
        assertEquals(100, HudSnap.clampAxis(100, 50, 400));
    }
    @Test void clampInsetKeepsOuterBoxInsideMarginFrame() {   // owner p.2/3: can't cross the edge line
        assertEquals(4,   HudSnap.clampAxisInset(-10, 50, 400, 4)); // left edge stops AT the margin, not 0
        assertEquals(346, HudSnap.clampAxisInset(999, 50, 400, 4)); // right: screen-size-margin = 400-50-4
        assertEquals(100, HudSnap.clampAxisInset(100, 50, 400, 4)); // interior untouched
    }

    // ---- no-overlap constraint (owner, v0.1.3) ----
    @Test void overlapsDetectsIntersectionButNotTouching() {
        int[] box = {100, 100, 40, 20};
        assertTrue(HudSnap.overlaps(120, 110, 40, 20, box));    // clearly inside
        assertFalse(HudSnap.overlaps(140, 100, 40, 20, box));   // left edge touches right edge → not overlap
        assertFalse(HudSnap.overlaps(100, 120, 40, 20, box));   // top touches bottom → not overlap
        assertFalse(HudSnap.overlaps(200, 200, 40, 20, box));   // far away
    }

    @Test void avoidOverlapPushesOutOnLeastPenetrationAxis() {
        int[][] others = {{100, 100, 40, 40}};
        // Small horizontal overlap (10px) vs large vertical overlap → push horizontally, to the left edge.
        int[] r = HudSnap.avoidOverlap(90, 100, 40, 40, others);   // box right (130) is 30 into the neighbour...
        assertFalse(HudSnap.overlaps(r[0], r[1], 40, 40, others[0]));
        assertEquals(60, r[0]);   // pushed to ox - w = 100 - 40
        assertEquals(100, r[1]);  // untouched axis
    }

    @Test void avoidOverlapPushesVerticallyWhenThatPenetratesLess() {
        int[][] others = {{100, 100, 40, 40}};
        // Deep horizontal overlap, shallow vertical → push up to oy - h.
        int[] r = HudSnap.avoidOverlap(105, 75, 40, 40, others);
        assertFalse(HudSnap.overlaps(r[0], r[1], 40, 40, others[0]));
        assertEquals(60, r[1]);   // oy - h = 100 - 40
    }

    @Test void avoidOverlapSettlesAgainstTwoNeighbours() {
        int[][] others = {{100, 100, 40, 40}, {60, 100, 40, 40}};   // two side-by-side boxes
        int[] r = HudSnap.avoidOverlap(80, 100, 40, 40, others);    // dropped between them
        assertFalse(HudSnap.overlapsAny(r[0], r[1], 40, 40, others));
    }

    @Test void avoidOverlapLeavesAClearBoxUntouched() {
        int[][] others = {{100, 100, 40, 40}};
        int[] r = HudSnap.avoidOverlap(200, 200, 40, 40, others);
        assertEquals(200, r[0]);
        assertEquals(200, r[1]);
    }

    @Test void placementFindsSpaceBesideIntersectingVanillaZones() {
        int[][] zones = {{0, 60, 110, 75}, {70, 105, 120, 45}, {188, 35, 52, 48}};
        int[] fit = HudSnap.nearestFree(84, 106, 50, 27, 240, 150, 4, zones, zones.length);
        assertNotNull(fit);
        assertFalse(HudSnap.overlapsAny(fit[0], fit[1], 50, 27, zones));
        assertTrue(fit[0] >= 4 && fit[0] + 50 <= 236 && fit[1] >= 4 && fit[1] + 27 <= 146);
    }

    @Test void placementCanDeclineWhenItCannotFit() {
        int[][] zone = {{0, 0, 100, 100}};
        assertNull(HudSnap.nearestFree(20, 20, 16, 16, 100, 100, 4, zone, 1));
        assertNull(HudSnap.nearestFree(20, 20, 93, 16, 100, 100, 4, zone, 0));
    }
}
