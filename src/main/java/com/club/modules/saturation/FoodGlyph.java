package com.club.modules.saturation;

import com.club.ui.theme.ClubSurfaces;

/** Nine-pixel food art used over the hunger bar and in the module sample. */
public final class FoodGlyph {
    private FoodGlyph() {}

    // Horizontal cut of the half-food fill follows the slanted interior, not a straight clip.
    private static final int[] HALF = {4, 3, 2, 3, 3, 4, 6, 7, 7};
    private static final String[] ART = {
            "..00.....",
            ".0120....",
            "021230...",
            "0233340..",
            ".034450..",
            "..04550..",
            "...000600",
            "......070",
            "......00."
    };
    // Index zero is the rim. Four shades of flesh, a glint, and two shades for the bone.
    private static final int[] EMPTY = {0xFF21171F, 0xFF826475, 0xFF614857, 0xFF453340, 0xFF382737, 0xFF2C1F2D, 0xFF604B59, 0xFF8C7280};
    private static final int[] GAIN = {0xFF371E2C, 0xFFFFF1E6, 0xFFFFB7CF, 0xFFEF86A9, 0xFFC5577E, 0xFF9A4163, 0xFFFFB9AA, 0xFFFFE6CC};
    private static final int[] FULL = {0xFF201319, 0xFFFFDEAC, 0xFFFC7855, 0xFFDC493B, 0xFFAA5130, 0xFF713928, 0xFFE0B992, 0xFFFFEACE};
    private static final int ACCENT = ClubSurfaces.ACCENT;

    @FunctionalInterface
    public interface Runs {
        void draw(int x, int y, int width, int color);
    }

    /** In the world, leave all filled food pixels (including hunger status and resource packs) intact. */
    public static void paint(Runs out, boolean sample, int food, int next, int reserve, int future, int pulse) {
        if (!sample && food == 2 && future == 0) return;
        int ghost = ((60 + pulse * 3 / 4) << 24) | (ACCENT & 0xFFFFFF);
        int alpha = sample ? 255 : 126 + pulse / 2;
        for (int row = 0; row < 9; row++) {
            int from = 0, ink = 0;
            for (int col = 0; col <= 9; col++) {
                int shade = col == 9 ? -1 : ART[row].charAt(col) - '0';
                int color = 0;
                if (shade == 0) {
                    if (col >= 9 - reserve) color = ACCENT;
                    else if (col >= 9 - future) color = ghost;
                    else if (sample) color = FULL[0];
                } else if (shade > 0) {
                    int required = col >= HALF[row] ? 1 : 2;
                    if (food >= required) color = sample ? FULL[shade] : 0;
                    else if (next >= required) color = (alpha << 24) | (GAIN[shade] & 0xFFFFFF);
                    else color = EMPTY[shade];
                }
                if (color != ink) {
                    if (ink != 0) out.draw(from, row, col - from, ink);
                    ink = color;
                    from = col;
                }
            }
        }
    }
}
