package com.club.ui.menu;

import com.club.ui.menu.ClubMenuScreen.Box;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MenuGeometryTest {
    @Test void settingsKeepTheSelectedRowVisibleInEitherColumn() {
        for (float w : new float[]{460, 520}) {
            float column = (w - 31) / 2;
            Box area = new Box(70, 120, w, 261);
            for (float y : new float[]{123, 194, 350}) {
                for (boolean right : new boolean[]{true, false}) {
                    Box row = new Box(right ? area.right() - column - 8 : area.x() + 4, y, column, 28);
                    for (int h : new int[]{148, 192, 245, 257}) {
                        Box card = MenuGeometry.settings(area, row, h, 250);
                        assertTrue(right ? card.right() < row.x() : card.x() > row.right());
                        assertInside(area, card);
                    }
                }
            }
        }
    }

    @Test void compactWindowFallsBackToStackingAndLimitsCardHeight() {
        Box area = new Box(13, 30, 234, 212);
        Box first = new Box(15, 32, 222, 28);
        Box last = new Box(15, 211, 222, 28);
        assertTrue(MenuGeometry.settings(area, first, 154, 250).y() >= first.bottom());
        assertTrue(MenuGeometry.settings(area, last, 154, 250).bottom() <= last.y());
        assertInside(area, MenuGeometry.settings(area, last, 257, 250));
    }

    @Test void settingsNameAndChevronStayOutsideTheSwitch() {
        for (float width : new float[]{187, 244, 360}) {
            Box row = new Box(50, 8, width, 28);
            Box toggle = MenuGeometry.toggle(row);
            assertInside(row, toggle);
            assertFalse(toggle.contains(row.cx(), row.cy()));
            assertFalse(toggle.contains(row.right() - 7, row.cy()));
            assertFalse(toggle.contains(toggle.right(), toggle.cy()));
            assertTrue(toggle.contains(toggle.cx(), toggle.cy()));
            assertTrue(toggle.contains(toggle.right() - 40, row.cy()), "caption toggles");
            assertTrue(toggle.contains(toggle.right() - 6, row.cy()), "knob toggles");
        }
    }

    private static void assertInside(Box outer, Box inner) {
        assertTrue(inner.x() >= outer.x() && inner.y() >= outer.y());
        assertTrue(inner.right() <= outer.right() && inner.bottom() <= outer.bottom());
    }
}
