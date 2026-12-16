package com.club.ui.hud;

import com.club.ui.Ui;
import com.club.ui.UiContext;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;

/** Stable digit cells keep a ticking number centred. Punctuation keeps its natural advance. */
final class HudText {
    private HudText() {}
    private static final String[] DIGITS = {"0","1","2","3","4","5","6","7","8","9"};

    private static boolean digit(char c) { return c >= '0' && c <= '9'; }
    private static float advance(char c, Weight weight, float size) {
        return digit(c) ? .625f * size : Ui.text().width(String.valueOf(c), weight, size);
    }
    static float width(String s, Weight weight, float size) {
        float total = 0;
        for (int i = 0; i < s.length(); i++) total += advance(s.charAt(i), weight, size);
        return total;
    }
    static void draw(UiContext ctx, String s, float x, float y, TextStyle style, float size, float scale) {
        float pen = x;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            String glyph = digit(c) ? DIGITS[c-'0'] : String.valueOf(c);
            float natural = Ui.text().width(glyph, style.weight, size);
            float width = digit(c) ? advance(c, style.weight, size) : natural;
            ctx.text().draw(glyph, pen + (width-natural) * scale * .5f, y, style);
            pen += width * scale;
        }
    }
}
