package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.ui.Color;
import com.club.ui.UiContext;
import com.club.ui.text.TextEffect;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;

/** Readable text over the game world. */
final class HudPaint {
    private HudPaint() {}

    static int secondary() {
        return ClubConfig.get().hud.style == 0 ? 0xFFDDD7E0 : 0xFFF7F5F8;
    }

    static TextEffect textShadow(float alpha) {
        return readingEffect(1, alpha);
    }

    static TextEffect readingEffect(float scale, float alpha) {
        return ClubConfig.get().hud.style == 1 ? shadow(scale, alpha) : TextEffect.NONE;
    }

    // A filled outline on a tiny MSDF atlas cell can tint the entire quad. Use an offset glyph instead.
    static TextEffect shadow(float scale, float alpha) {
        float offset = Math.max(.52f, .72f * scale);
        return new TextEffect.Shadow(.22f * scale, offset, 0, Color.scaleAlpha(0xF40C0B10, alpha));
    }

    static void surface(UiContext ctx, float x, float y, float w, float h, float scale, float alpha) {
        int style = ClubConfig.get().hud.style;
        if (style == 1 || w <= 0 || h <= 0) return;
        // Centre the falloff on the old boundary. Only the backdrop is feathered.
        boolean contrast = style == 2;
        float feather = Math.min(Math.min(w, h) * .32f, (contrast ? 2.25f : 3.25f) * scale);
        float inset = feather * .5f;
        float radius = Math.max(0, Math.min(Math.min(w, h) * .5f, 5.5f * scale) - inset);
        int start = contrast ? 0xF9090A0F : 0xA0402A37;
        int end = contrast ? start : 0xB51D1620;
        if (!contrast) ctx.renderer().cloverShadow(x, y, w, h, scale, Color.scaleAlpha(0xFFFFB0CA, alpha));
        ctx.renderer().softGradient(x + inset, y + inset, w - feather, h - feather, radius, feather,
                Color.scaleAlpha(start, alpha), Color.scaleAlpha(end, alpha));
    }

    static void divider(UiContext ctx, float x, float y, float w, float h, float alpha) {
        if (ClubConfig.get().hud.style != 1)
            ctx.renderer().rect(x, y, w, h, Color.scaleAlpha(0x29FFDAE9, alpha));
    }

    /** A slot or effect initial for a missing sprite. */
    static void iconLetter(UiContext ctx, String initial, float x, float y, float box, float s, int color, float a) {
        if (a <= 0f) return;
        float size = 9f * s;
        float w = ctx.text().width(initial, Weight.SEMIBOLD, size);
        float lh = ctx.text().lineHeight(Weight.SEMIBOLD, size);
        ctx.text().draw(initial, x + (box * s - w) / 2f, y + (box * s - lh) / 2f,
                TextStyle.of(Weight.SEMIBOLD, size, Color.scaleAlpha(color, a)).effect(textShadow(a)));
    }
}
