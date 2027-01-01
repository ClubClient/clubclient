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

        track(r, right, cy, amount, hot, 5, pressed ? 2.8f : 3.2f + .2f * hot);
    }

    public static void track(UiRenderer r, float right, float cy, float amount, float hot) {
        track(r, right, cy, amount, hot, 5.25f, 3.55f + .25f * hot);
    }

    private static void track(UiRenderer r, float right, float cy, float amount, float hot,
                              float halfHeight, float radius) {
        float x = right - 20;
        int fill = Color.lerp(0xFF363B4D, 0xFFDD86A8, amount);
        int edge = Color.lerp(0x20D9E1FF, 0x38FFEAF3, amount);
        r.roundedRect(x, cy - halfHeight, 20, 2 * halfHeight, halfHeight,
                Color.lerp(fill, 0xFFF7F7FA, .12f * hot));
        r.border(x, cy - halfHeight, 20, 2 * halfHeight, halfHeight, .5f,
                Color.lerp(edge, 0x66FFF5FA, hot));

        float stretch = 3 * amount * (1 - amount);
        float cx = x + halfHeight + (20 - 2 * halfHeight) * amount;
        float left = cx - radius - stretch;
        float width = 2 * (radius + stretch);
        r.roundedRect(left, cy - radius + .5f, width, 2 * radius, radius, 0x35090A13);
        r.roundedRect(left, cy - radius, width, 2 * radius, radius,
                Color.lerp(0xFFC4CAD9, 0xFFFFFBFD, amount));
    }
}
