package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.ui.Color;
import com.club.ui.UiContext;
import com.club.ui.UiRenderer;
import com.club.ui.Axis;
import com.club.ui.theme.ClubSurfaces;
import com.club.ui.text.TextEffect;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;

/** Readable text over the game world. */
final class HudPaint {
    private HudPaint() {}

    static final int ACCENT = 0xFFFFACC7;
    static final int READING = 0xFFFFFEFD;
    static final int MUTED = 0xFFD3D5E0;

    static int cloverFill(int tint, int opacity, boolean bottom) {
        int rgb = switch (tint) {
            case 1 -> bottom ? 0x14121F : 0x2E2039;
            case 2 -> bottom ? 0x1C1019 : 0x38212C;
            default -> bottom ? 0x10121B : 0x1B1E2A;
        };
        int percent = opacity + (bottom ? 3 : -3);
        return Color.withAlpha(rgb, (percent * 255 + 50) / 100);
    }

    static int secondary() {
        return ClubConfig.get().hud.style == 0 ? MUTED : 0xFFF7F5F8;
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

    static void surface(UiContext ctx, String id, float x, float y, float w, float h,
                        float scale, float alpha, boolean sampleWorld) {
        var hud = ClubConfig.get().hud;
        int style = hud.style;
        if (style == 1 || w <= 0 || h <= 0 || alpha <= 0) return;
        if (style == 0) {
            glass(ctx.renderer(), hud, id, null, x, y, w, h, 0, scale, alpha, sampleWorld);
            return;
        }
        float feather = Math.min(Math.min(w, h) * .32f, 2.25f * scale);
        float inset = feather * .5f;
        float radius = Math.max(0, Math.min(Math.min(w, h) * .5f, 5.5f * scale) - inset);
        int color = Color.scaleAlpha(0xF9090A0F, alpha);
        ctx.renderer().softGradient(x + inset, y + inset, w - feather, h - feather, radius, feather, color, color);
    }

    /** One scene sample and one outside rim, even when two joined widgets have different fills. */
    static void glass(UiRenderer r, ClubConfig.Hud hud, String id, String adjacent,
                      float x, float y, float w, float h, float seam, float scale, float alpha, boolean sampleWorld) {
        float radius = Math.min(CloverLayout.RADIUS * scale, Math.min(w, h) * .5f);
        // The tint below supplies the transparency. Do not mix sharp GUI pixels (such as
        // the player list) back into the filtered world for an already visible widget.
        if (sampleWorld) r.backdrop(x, y, w, h, radius, 1.38f, alpha);
        int tint = hud.tintFor(id), opacity = hud.opacityFor(id);
        int top = Color.scaleAlpha(cloverFill(tint, opacity, false), alpha);
        int bottom = Color.scaleAlpha(cloverFill(tint, opacity, true), alpha);
        if (adjacent == null || (hud.tintFor(adjacent) == tint && hud.opacityFor(adjacent) == opacity)) {
            r.gradient(x, y, w, h, radius, top, bottom, Axis.VERTICAL);
        } else {
            int otherTint = hud.tintFor(adjacent), otherOpacity = hud.opacityFor(adjacent);
            r.verticalSlice(x, y, w, h, radius, x, seam, top, bottom);
            r.verticalSlice(x, y, w, h, radius, seam, x + w,
                    Color.scaleAlpha(cloverFill(otherTint, otherOpacity, false), alpha),
                    Color.scaleAlpha(cloverFill(otherTint, otherOpacity, true), alpha));
        }
        ClubSurfaces.glassEdge(r, x, y, w, h, radius, .5f * scale, alpha);
    }

    static void separator(UiContext ctx, float x, float cy, float scale, float alpha) {
        ctx.renderer().rect(x, cy - 3.5f * scale, .5f * scale, 7f * scale, Color.scaleAlpha(0x2DF1EDF3, alpha));
    }

    static void divider(UiContext ctx, float x, float y, float w, float h, float alpha) {
        if (ClubConfig.get().hud.style != 1)
            ctx.renderer().rect(x, y, w, h, Color.scaleAlpha(0x29FFDAE9, alpha));
    }

    /** A slot or effect initial for a missing sprite. */
    static void iconLetter(UiContext ctx, String initial, float x, float y, float box, float s, int color, float a) {
        if (a <= 0f) return;
        float size = 9f * s;
        Weight face = ClubConfig.get().hud.style == 0 ? Weight.CLOVER : Weight.SEMIBOLD;
        float w = ctx.text().width(initial, face, size);
        float cy = y + box * s * .5f;
        float top = face == Weight.CLOVER ? HudText.cloverTop(ctx, cy, 9f, s)
                : cy - ctx.text().lineHeight(face, size) * .5f;
        ctx.text().draw(initial, x + (box * s - w) * .5f, top,
                TextStyle.of(face, size, Color.scaleAlpha(color, a)).effect(textShadow(a)));
    }
}
