package com.club.ui.menu;

import com.club.compat.Mtx;
import com.club.ui.backend.UiTexture;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/** The two halves of menu-ornaments.svg use the same local coordinates. */
enum MenuOrnaments {
    ORBIT(0, 0, 64, 64),
    RULE_END(0, 66, 64, 16),
    CENTRE(68, 2, 40, 80),
    // Sample just the flower in CENTRE, excluding its two dots and separator.
    BLOSSOM(76, 30, 24, 24, .25f),
    PETAL(41, 68, 11, 12, .32f);

    private static final Identifier SHEET = Identifier.of("club", "ui/menu-ornaments.png");
    private static final int DENSITY = 4;
    private static final int THEME_WIDTH = 112 * DENSITY;
    private static final int HEIGHT = 84 * DENSITY;
    private final int u, v, w, h;
    private final float scale;

    MenuOrnaments(int u, int v, int width, int height) {
        this(u, v, width, height, 492f / 1044f);
    }

    MenuOrnaments(int u, int v, int width, int height, float scale) {
        this.u = u;
        this.v = v;
        this.w = width;
        this.h = height;
        this.scale = scale;
    }

    void draw(DrawContext context, float cx, float cy) {
        float sky=ClubMenuScreen.skyWeight();
        drawLayer(context,cx,cy,0,1-sky,false);
        if(this!=BLOSSOM)drawLayer(context,cx,cy,0,sky,true);
    }

    void drawLayer(DrawContext context,float cx,float cy,float angle,float opacity,boolean sky){
        if(opacity<=0)return;
        Mtx.push(context);
        try {
            Mtx.translate(context,cx,cy);
            if(angle!=0){
                //? if <1.21.5 {
                context.getMatrices().multiply(net.minecraft.util.math.RotationAxis.POSITIVE_Z.rotation(angle));
                //?} else {
                /*context.getMatrices().rotate(angle);*/
                //?}
            }
            Mtx.scale(context,scale);
            UiTexture.draw(context,SHEET,-w/2,-h/2,w,h,u*DENSITY+(sky?THEME_WIDTH:0),v*DENSITY,
                    w*DENSITY,h*DENSITY,2*THEME_WIDTH,HEIGHT,opacity);
        } finally {
            Mtx.pop(context);
        }
    }
}
