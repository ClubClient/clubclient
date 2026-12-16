package com.club.ui.theme;

import com.club.ui.Axis;
import com.club.ui.Color;
import com.club.ui.UiRenderer;

/** Surfaces shared by the module catalogue and its settings screens. */
public final class ClubSurfaces {
    public static final int PANEL = 0xFF2C1F27;
    public static final int FIELD = 0xFF2C2026;
    public static final int EDGE = 0xFF5D3F49;
    public static final int RULE = 0xFF503B43;
    public static final int TEXT = 0xFFFFF7F6;
    public static final int MUTED = 0xFFDFC4C8;
    public static final int ACCENT = 0xFFCF9BB0;
    public static final int MENU_ACCENT = 0xFFDA779F;
    public static final int MENU_SELECTED = 0xFF55243C;
    public static final int SELECTED = 0xFF70424D;
    public static final int HOVER = 0xFF4A3039;

    private ClubSurfaces() {}

    public static void panel(UiRenderer r, float x, float y, float w, float h, float radius, boolean menuStyle) {
        r.shadow(x, y, w, h, radius, 0, 3, 8, 0x54140910);
        r.gradient(x, y, w, h, radius, menuStyle ? 0xFF291B25 : 0xFF412B36, menuStyle ? 0xFF15151C : 0xFF211B20, Axis.DIAGONAL);
        if (r.isResolutionIndependent()) {
            int light = menuStyle ? 0x427B2848 : 0x99713F39;
            r.gradient(x, y, w, h, radius, light, Color.withAlpha(light, 0), Axis.CORNER);
        }
        r.border(x, y, w, h, radius, .7f, menuStyle ? 0xFF59404D : EDGE);
    }

    public static void well(UiRenderer r, float x, float y, float w, float h, float radius) {
        r.gradient(x, y, w, h, radius, 0xFF211A22, 0xFF14141A, Axis.DIAGONAL);
        r.border(x, y, w, h, radius, .6f, 0xAE78546B);
    }

    public static void card(UiRenderer r, float x, float y, float w, float h, float hover, float press) {
        float radius = 7.5f;
        r.shadow(x, y, w, h, radius, 0, 2 - press, 4 - 2 * press, 0x5910090E);
        r.gradient(x, y, w, h, radius, Color.lerp(0xFF4C3035, 0xFF624047, hover),
                Color.lerp(0xFF332226, 0xFF3D292E, hover), Axis.DIAGONAL);
        r.border(x, y, w, h, radius, .6f, Color.lerp(0xFF65474D, 0xFF8A6068, hover));
    }

    public static void slider(UiRenderer r, float x, float y, float width, float fraction, float height, float thumbWidth, int fill) {
        slider(r, x, y, width, fraction, height, thumbWidth, fill, true);
    }

    public static void slider(UiRenderer r, float x, float y, float width, float fraction, float height,
                              float thumbWidth, int fill, boolean enabled) {
        drawSlider(r, x, y, width, fraction, height, thumbWidth, 12.5f, fill, enabled, 0xFF64545C);
    }

    public static void menuSlider(UiRenderer r, float x, float y, float width, float fraction, float height,
                                  float thumbWidth, int fill, boolean enabled) {
        drawSlider(r, x, y, width, fraction, height, thumbWidth, thumbWidth + 1, fill, enabled, 0xFF907985);
    }

    public static void offsetSlider(UiRenderer r, float x, float y, float width, float fraction) {
        float mid = x + width * .5f, point = x + width * fraction;
        r.roundedRect(x, y - 1.4f, width, 2.8f, 1.4f, 0xFF907985);
        r.rect(mid - .38f, y - 3.2f, .76f, 6.4f, MUTED);
        if (Math.abs(point - mid) > .01f)
            r.roundedRect(Math.min(mid, point), y - 1.4f, Math.abs(point - mid), 2.8f, 1.4f, ACCENT);
        r.roundedRect(point - 4.15f, y - 4.65f, 8.3f, 9.3f, 3.2f, 0xFF231820);
        r.roundedRect(point - 3.5f, y - 4, 7, 8, 2.7f, TEXT);
    }

    private static void drawSlider(UiRenderer r, float x, float y, float width, float fraction, float height,
                                   float thumbWidth, float thumbHeight, int fill, boolean enabled, int track) {
        r.roundedRect(x, y - height / 2, width, height, height / 2, enabled ? track : 0xFF483E45);
        if (fraction > 0) r.roundedRect(x, y - height / 2, width * fraction, height, height / 2, fill);
        float thumbX = x + width * fraction - thumbWidth / 2;
        r.roundedRect(thumbX - .65f, y - thumbHeight / 2 - .65f, thumbWidth + 1.3f, thumbHeight + 1.3f, 3.2f, 0xFF231820);
        r.roundedRect(thumbX, y - thumbHeight / 2, thumbWidth, thumbHeight, 2.7f, enabled ? TEXT : 0xFF9B8990);
    }
}
