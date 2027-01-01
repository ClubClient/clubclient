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
    public static boolean constellation() { return com.club.config.ClubConfig.get().constellation; }
    public static int menuAccent(){return constellation()?0xFFAA93D7:MENU_ACCENT;}

    /** The screen captures its background before drawing any dimming or shadows. */
    public static void menuPanel(UiRenderer r, float x, float y, float w, float h) {
        menuPanel(r,x,y,w,h,constellation()?1:0);
    }

    public static void menuPanel(UiRenderer r, float x,float y,float w,float h,float sky) {
        var cfg=com.club.config.ClubConfig.get();
        if(!cfg.menuLite) {
            r.shadow(x,y,w,h,10,0,5,15,0x36050812);
            r.shadow(x,y,w,h,10,0,1,3.5f,0x27070810);
        }
        // Keep text legible over detailed blocks when the world stays in focus.
        int top=Color.lerp(0xD0191C27,0xD824243D,sky);
        int bottom=Color.lerp(0xBA131521,0xAC1A1B30,sky);
        if(!cfg.blurMenu()){
            top=Color.withAlpha(top,0xF2);
            bottom=Color.withAlpha(bottom,0xEC);
        }
        r.gradient(x,y,w,h,10,top,bottom,Axis.VERTICAL);
        if(!cfg.menuLite && sky<1 && r.isResolutionIndependent())
            r.gradient(x,y,w,h,10,Color.scaleAlpha(0x167F7C9C,1-sky),0x007F7C9C,Axis.CORNER);
        glassEdge(r,x,y,w,h,10,.5f,1-.15f*sky);
    }

    public static void glassEdge(UiRenderer r, float x, float y, float w, float h,
                                 float radius, float stroke, float alpha) {
        float line = r.isResolutionIndependent() ? stroke : Math.max(1f, stroke);
        r.border(x, y, w, h, radius, line, Color.scaleAlpha(0x1BFAFAFF, alpha));
        if (w > radius * 2 && r.isResolutionIndependent()) {
            r.rect(x + radius, y, w - radius * 2, stroke, Color.scaleAlpha(0x19FFFFFF, alpha));
        }
    }

    public static void menuWell(UiRenderer r, float x, float y, float w, float h, float radius) {
        r.gradient(x, y, w, h, radius, 0x800B0D18, 0x6410131E, Axis.VERTICAL);
        r.border(x, y, w, h, radius, .5f, 0x16ECEEFF);
    }

    public static void menuPopover(UiRenderer r,float x,float y,float w,float h,float sky) {
        boolean lite=com.club.config.ClubConfig.get().menuLite;
        if(!lite) r.shadow(x,y,w,h,7,0,4,12,0x80050812);
        r.gradient(x,y,w,h,7,Color.lerp(0xFF303344,0xFD34334C,sky),
                Color.lerp(0xFF20232F,0xFD232338,sky),Axis.VERTICAL);
        if(!lite && sky<1 && r.isResolutionIndependent())
            r.gradient(x,y,w,h,7,Color.scaleAlpha(0x17FF9FC4,1-sky),0x00FF9FC4,Axis.CORNER);
        glassEdge(r,x,y,w,h,7,.5f,1-.12f*sky);
    }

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
        float progress = Math.clamp(fraction, 0f, 1f);
        float cx = x + width * progress;
        float radius = thumbWidth * .5f;
        r.roundedRect(x, y - height / 2, width, height, height / 2, enabled ? 0xFF494E61 : 0xFF343744);
        if (progress > 0) r.gradient(x, y - height / 2, width * progress, height, height / 2,
                Color.lerp(fill, 0xFFB9749D, .28f), fill, Axis.HORIZONTAL);
        r.circle(cx, y + .55f, radius + .8f, 0x760B0E18);
        r.circle(cx, y, radius, enabled ? 0xFFFFF9FC : 0xFF9095A4);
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
