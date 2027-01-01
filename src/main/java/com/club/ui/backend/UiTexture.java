package com.club.ui.backend;

import com.club.ui.Color;
import com.club.ui.Ui;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/** Draw an atlas region, including the current UI opacity on both rendering backends. */
public final class UiTexture {
    private UiTexture() {}

    public static void draw(DrawContext ctx,Identifier image,int x,int y,int w,int h,
                        float u,float v,int sw,int sh,int tw,int th,float opacity){
        drawTinted(ctx,image,x,y,w,h,u,v,sw,sh,tw,th,Color.scaleAlpha(0xFFFFFFFF,opacity));
    }

    public static void drawTinted(DrawContext ctx,Identifier image,int x,int y,int w,int h,
                                  float u,float v,int sw,int sh,int tw,int th,int tint){
        float alpha=Color.af(tint)*Ui.renderer().currentOpacity();
        if(alpha<1f/255)return;
        //? if <1.21.5 {
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(Color.rf(tint),Color.gf(tint),Color.bf(tint),alpha);
        try {
            ctx.drawTexture(image,x,y,w,h,u,v,sw,sh,tw,th);
        } finally {
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f,1f,1f,1f);
        }
        //?} else {
        /*ctx.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED,image,
                x,y,u,v,w,h,sw,sh,tw,th,Color.scaleAlpha(tint,Ui.renderer().currentOpacity()));*/
        //?}
    }
}
