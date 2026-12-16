package com.club.ui.component;

import com.club.ui.Words;

import com.club.ui.Color;
import com.club.ui.UiRenderer;
import com.club.ui.UiText;
import com.club.ui.text.Align;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;

/** The caption follows the real value immediately, even when a click reverses a slide. */
public final class SwitchPaint {
    public static final int ON = 0xFFC687A0;
    private static final int OFF = 0xFF938D99;

    private SwitchPaint() {}

    public static void draw(UiRenderer r, UiText text, float right, float cy, boolean on,
                            float amount, float hot, boolean pressed) {
        float x = right - 20;
        Weight weight = on ? Weight.SEMIBOLD : Weight.MEDIUM;
        int label = on ? ON : OFF;
        text.draw(Words.text(on ? "On" : "Off"), x - 4, cy - text.lineHeight(weight, 8.5f) / 2,
                TextStyle.of(weight, 8.5f, Color.scaleAlpha(label, r.currentOpacity())).align(Align.RIGHT));

        int fill = Color.lerp(0xFF1D1C24, 0xFF914663, amount);
        int edge = Color.lerp(0xFF615D69, 0xFFB36A85, amount);
        r.roundedRect(x, cy - 5, 20, 10, 5, Color.lerp(fill, edge, .20f * hot));
        r.border(x, cy - 5, 20, 10, 5, .65f, edge);

        float radius = pressed ? 2.8f : 3.2f + .2f * hot;
        float stretch = 5 * amount * (1 - amount);
        float left = x + 5 + 10 * amount - radius - stretch;
        float width = 2 * (radius + stretch);
        if (on) {
            r.roundedRect(left, cy - radius, width, 2 * radius, radius, 0xFFEAC1D1);
        } else {
            r.border(left, cy - radius, width, 2 * radius, radius, 1.1f, 0xFF9993A0);
        }
    }
}
