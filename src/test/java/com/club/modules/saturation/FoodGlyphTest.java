package com.club.modules.saturation;

import com.club.ui.theme.ClubSurfaces;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FoodGlyphTest {
    private static int[][] render(boolean menu, int food, int next, int reserve, int future) {
        int[][] pixel = new int[9][9];
        FoodGlyph.paint((x, y, width, color) -> {
            assertTrue(width > 0);
            for (int col = x; col < x + width; col++) {
                assertEquals(0, pixel[y][col]);
                pixel[y][col] = color;
            }
        }, menu, food, next, reserve, future, 140);
        return pixel;
    }

    @Test void visibleReserveUsesTheClubAccentAndOnlyTheRequestedWidth() {
        for (int width = 0; width <= 9; width++) {
            var art = render(false, 2, 2, width, 9);
            assertEquals(0, art[2][2]);
            for (int y = 0; y < 9; y++) for (int x = 0; x < 9; x++) {
                int color = art[y][x];
                if (color == 0) continue;
                assertEquals(ClubSurfaces.ACCENT & 0xFFFFFF, color & 0xFFFFFF);
                assertEquals(x >= 9 - width, (color >>> 24) == 255);
            }
        }
        assertEquals(ClubSurfaces.ACCENT, render(false, 2, 2, 9, 9)[0][2]);
    }

    @Test void previewNeverPaintsOverTheFilledHalf() {
        int[][] gain = render(false, 1, 2, 0, 0);
        assertEquals(0, gain[1][3]);
        assertEquals(0, gain[2][2]);
        assertEquals(0, gain[3][3]);
        assertNotEquals(0, gain[3][2]);
        assertNotEquals(0, gain[5][3]);
        for (int[] row : render(false, 2, 2, 0, 0)) assertArrayEquals(new int[9], row);
    }

    @Test void emptyAndPredictedFoodHaveDistinctHighlightShadowAndBone() {
        int[][] empty = render(false, 0, 0, 0, 0), gain = render(false, 0, 2, 0, 0);
        for (int[][] art : new int[][][]{empty, gain}) {
            assertNotEquals(art[2][2], art[5][4]);
            assertNotEquals(art[7][7], art[6][6]);
            assertEquals(0, art[8][0]);
        }
        assertNotEquals(empty[3][3], gain[3][3]);
    }
}
