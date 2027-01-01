package com.club.ui.menu;

import com.club.ui.menu.ClubMenuScreen.Box;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MenuGeometryTest {
    @Test void compactMultipliersKeepTheSignificantDigitsInBothLanguages() {
        assertEquals("1×", MenuCatalog.multiplier(1f, true));
        assertEquals("1,05×", MenuCatalog.multiplier(1.05f, true));
        assertEquals("0,5×", MenuCatalog.multiplier(.5f, true));
        assertEquals("1.25×", MenuCatalog.multiplier(1.25f, false));
        assertEquals("4×", MenuCatalog.multiplier(4f, false));
    }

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
            Box title = MenuGeometry.titleTarget(row, true);
            Box arrow = MenuGeometry.arrow(row);
            assertInside(row, toggle);
            assertInside(row, title);
            assertInside(row, arrow);
            assertEquals(title.right(), toggle.x());
            assertEquals(arrow.x(), MenuGeometry.titleTarget(row, false).right());
            for (float x = row.x(); x < row.right(); x += .25f) {
                int count = 0;
                for (Box target : new Box[]{title, toggle, arrow}) if (target.contains(x, row.cy())) count++;
                assertEquals(1, count, "card hit regions at " + x);
            }
            assertFalse(toggle.contains(row.cx(), row.cy()));
            assertFalse(toggle.contains(row.right() - 7, row.cy()));
            assertFalse(toggle.contains(toggle.right(), toggle.cy()));
            assertTrue(toggle.contains(toggle.cx(), toggle.cy()));
            assertFalse(toggle.contains(toggle.right() - 40, row.cy()), "title opens settings");
            assertTrue(toggle.contains(toggle.right() - 24, row.cy()), "off knob toggles");
            assertEquals(MenuGeometry.arrow(row).x(), toggle.right());
            assertTrue(toggle.contains(toggle.right() - 6, row.cy()), "knob toggles");
        }
    }

    @Test void sliderValuesDoNotDriftWithRepeatedSteps() {
        float[] value = {0};
        var slider = new MenuContent.SliderSetting("Test", -1, 1, .01f, () -> value[0], v -> value[0] = v);
        MenuDetails.sliderValue(slider, -5);
        assertEquals(-1f, value[0]);
        for (int i = 0; i < 137; i++) MenuDetails.sliderValue(slider, slider.get().get() + slider.step());
        assertEquals(.37f, value[0]);
        MenuDetails.sliderValue(slider, 5);
        assertEquals(1f, value[0]);
    }

    @Test void settingsDisplaceWholeRowsAndStayClearOfTheSelectedColumn() {
        Box rows = new Box(240, 161, 474, 248);
        Box well = new Box(238, 158, 484, 258);
        for (int i = 0; i < 8; i++) {
            Box anchor = new Box(484, 162 + 31 * i, 228, 28);
            for (int height : new int[]{104, 138, 148, 154, 188, 192, 194, 245, 257}) {
                Box panel = MenuGeometry.alignToRows(MenuGeometry.settings(well, anchor, height, 250), rows, 31);
                assertInside(well, panel);
                assertFalse(MenuGeometry.overlaps(anchor, panel));
                int hidden = 0;
                for (int j = 0; j < 8; j++) {
                    if (MenuGeometry.overlaps(new Box(241, 162 + 31 * j, 228, 28), panel)) hidden++;
                }
                assertEquals(Math.min(8, (height + 30) / 31), hidden);
            }
        }
    }

    private static void assertInside(Box outer, Box inner) {
        assertTrue(inner.x() >= outer.x() && inner.y() >= outer.y());
        assertTrue(inner.right() <= outer.right() && inner.bottom() <= outer.bottom());
    }
}
