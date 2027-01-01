package com.club.ui.hud;

import com.club.ui.Color;
import com.club.ui.IconGlyph;
import com.club.ui.Ui;
import com.club.ui.UiContext;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;

/** Clover uses native tabular digits. Other styles reserve individual digit cells. */
public final class HudText {
    private HudText() {}
    private static final String[] DIGITS = {"0","1","2","3","4","5","6","7","8","9"};

    private record Run(String text, Weight weight, float size) {}
    private static final java.util.Map<Run, Float> widths = new java.util.HashMap<>();
    private static Object language, profile, backend;
    private static int generation;

    public static void invalidate() {
        widths.clear();
        generation++;
    }

    static int generation() {
        var current = net.minecraft.util.Language.getInstance();
        var config = com.club.config.ClubConfig.get().hud;
        if (language != current || profile != config || backend != Ui.text()) {
            invalidate();
            language = current;
            profile = config;
            backend = Ui.text();
        }
        return generation;
    }

    static float measure(String text, Weight weight, float size) {
        var key = new Run(text, weight, size);
        Float cached = widths.get(key);
        if (cached != null) return cached;
        if (widths.size() >= 512) widths.clear();
        float result = Ui.text().width(text, weight, size);
        widths.put(key, result);
        return result;
    }

    private static boolean digit(char c) { return c >= '0' && c <= '9'; }
    private static float advance(char c, Weight weight, float size) {
        return digit(c) ? .625f * size : measure(String.valueOf(c), weight, size);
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
            float natural = measure(glyph, style.weight, size);
            float width = digit(c) ? advance(c, style.weight, size) : natural;
            ctx.text().draw(glyph, pen + (width-natural) * scale * .5f, y, style);
            pen += width * scale;
        }
    }

    /** Plex capitals are .698 em high. Centre the visible type independently of the line box. */
    static float cloverTop(UiContext ctx, float cy, float size, float scale) {
        return cloverTop(ctx, cy, size, scale, Weight.CLOVER);
    }

    static float cloverTop(UiContext ctx, float cy, float size, float scale, Weight face) {
        return cy + (.35f * size - ctx.text().ascent(face, size)) * scale;
    }

    /** Keep the common range steady, but never clip a longer reading. */
    static float meterField(String value, String sample) {
        return Math.max(measure(value, Weight.CLOVER, CloverLayout.NUMBER),
                measure(sample, Weight.CLOVER, CloverLayout.NUMBER));
    }

    static int[] meterSize(float numberWidth, String unit) {
        float unitWidth = measure(unit, Weight.CLOVER_MEDIUM, CloverLayout.UNIT);
        return new int[]{CloverLayout.meterWidth(IconGlyph.available(), numberWidth, unitWidth), CloverLayout.HEIGHT};
    }

    static void meter(UiContext ctx, float x, float y, IconGlyph icon, String value,
                      float numberWidth, String unit, float scale, float alpha) {
        float cy = y + CloverLayout.HEIGHT * .5f * scale;
        boolean showIcon = IconGlyph.available();
        if (showIcon) {
            float size = CloverLayout.ICON * scale;
            icon.draw(ctx, x + CloverLayout.LEFT * scale, cy - size * .5f, size,
                    Color.scaleAlpha(HudPaint.ACCENT, alpha));
        }
        float left = x + CloverLayout.textX(showIcon) * scale;
        float ink = measure(value, Weight.CLOVER, CloverLayout.NUMBER);
        // The field remains stable, but the unit travels with the digits. Divide the
        // remaining room between the icon gap and the trailing margin.
        float inset = Math.max(0, numberWidth - ink) * .5f;
        left += inset * scale;
        ctx.text().draw(value, left, cloverTop(ctx, cy, CloverLayout.NUMBER, scale),
                TextStyle.of(Weight.CLOVER, CloverLayout.NUMBER * scale, Color.scaleAlpha(HudPaint.READING, alpha)));
        ctx.text().draw(unit, left + (ink + CloverLayout.UNIT_GAP) * scale,
                cloverTop(ctx, cy, CloverLayout.UNIT, scale, Weight.CLOVER_MEDIUM),
                TextStyle.of(Weight.CLOVER_MEDIUM, CloverLayout.UNIT * scale, Color.scaleAlpha(HudPaint.MUTED, alpha)));
    }

    static void valueAndUnit(UiContext ctx, float x, float cy, String value, float reserve, float size,
                             String label, float labelSize, float gap, float scale, float alpha) {
        float top = cy - Ui.text().lineHeight(Weight.SEMIBOLD, size) * .5f * scale;
        float baseline = Ui.text().ascent(Weight.SEMIBOLD, size) - Ui.text().ascent(Weight.MEDIUM, labelSize);
        var effect = HudPaint.readingEffect(scale, alpha);
        float inset = Math.max(0, reserve - width(value, Weight.SEMIBOLD, size));
        draw(ctx, value, x + inset * scale, top,
                TextStyle.of(Weight.SEMIBOLD, size * scale, com.club.ui.Color.scaleAlpha(
                        com.club.ui.theme.Tokens.palette().textHi(), alpha)).effect(effect), size, scale);
        ctx.text().draw(label, x + (reserve + gap) * scale, top + baseline * scale,
                TextStyle.of(Weight.MEDIUM, labelSize * scale,
                        com.club.ui.Color.scaleAlpha(HudPaint.secondary(), alpha)).effect(effect));
    }
}
