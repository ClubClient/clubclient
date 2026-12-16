package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.hud.HitDistanceTracker;
import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.UiContext;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;
import com.club.ui.theme.Tokens;
import net.minecraft.client.MinecraftClient;

import java.util.Locale;

/** Local eye-to-box measurement. Server damage is not confirmed by an attack callback. */
public final class HitDistanceElement extends HudElement {
    private static final float TEXT_SIZE = 10.5f;
    private static final float UNIT_SIZE = 9.2f;
    private static final float PAD_X = 6f;
    private static final float GAP   = 3f;                     // number ↔ unit
    private static final int   CONTENT_H = 19;
    private static final String UNIT = "blocks";
    /** Box width comes from this fixed number template so a changing reading never resizes the chip
     *  (reach is single-digit, so every value is "d.dd"). */
    private static final String NUM_TEMPLATE = "0.00";

    public HitDistanceElement() { super("hitDistance"); }
    @Override public String displayName() { return "Hit Distance"; }

    private ClubConfig.Hud h() { return ClubConfig.get().hud; }
    @Override public int   cfgX() { return h().hitDistanceX; }
    @Override public int   cfgY() { return h().hitDistanceY; }
    @Override public void  cfgX(int v) { h().hitDistanceX = v; }
    @Override public void  cfgY(int v) { h().hitDistanceY = v; }
    @Override public float cfgScale() { return h().hitDistanceScale; }
    @Override public boolean cfgEnabled() { return h().hitDistance; }

    /** Default just below Target Info, to the right of the crosshair. */
    @Override public int autoX(MinecraftClient mc) {
        return com.club.ui.ClubCanvas.widthI(mc) / 2 + Math.max(34, Math.round(30 / com.club.ui.ClubCanvas.scale(mc)));
    }
    @Override public int autoY(MinecraftClient mc) {
        return com.club.ui.ClubCanvas.heightI() / 2 - 8;
    }

    /** Always show a sample in the editor. */
    @Override public boolean hasContent(MinecraftClient mc) {
        return !live(mc) || HitDistanceTracker.hasHit(System.currentTimeMillis());
    }

    @Override public int[] contentSize(MinecraftClient mc, boolean live) {
        float w = 2 * PAD_X + HudText.width(NUM_TEMPLATE, Weight.SEMIBOLD, TEXT_SIZE)
                + GAP + Ui.text().width(com.club.ui.Words.text(UNIT), Weight.MEDIUM, UNIT_SIZE);
        return new int[]{ (int) Math.ceil(w), CONTENT_H };
    }

    /** The number part of the readout (unit-tested): two decimals, ROOT locale (a dot, never a comma). */
    public static String numberText(double d) { return String.format(Locale.ROOT, "%.2f", d); }

    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        // Editor sample shows a representative reading; in-world we draw the last hit's distance (valid whenever
        // the element is on screen — hasContent gates that, and the value persists through the fade-out).
        String num = live ? numberText(HitDistanceTracker.distance()) : numberText(2.34);
        int col = Color.scaleAlpha(Tokens.palette().textHi(), alpha);

        // Number and unit share a baseline (the smaller unit sits ON the number's baseline, not floating).
        float lhNum = Ui.text().lineHeight(Weight.SEMIBOLD, TEXT_SIZE);
        float numYTop = oy + (CONTENT_H - lhNum) * 0.5f * s;
        float baseShift = (ctx.text().ascent(Weight.SEMIBOLD, TEXT_SIZE) - ctx.text().ascent(Weight.MEDIUM, UNIT_SIZE)) * s;
        float numX = ox + PAD_X * s;
        float unitX = numX + (HudText.width(num, Weight.SEMIBOLD, TEXT_SIZE) + GAP) * s;

        var outline = HudPaint.readingEffect(s, alpha);
        HudText.draw(ctx, num, numX, numYTop, TextStyle.of(Weight.SEMIBOLD, TEXT_SIZE * s, col).effect(outline), TEXT_SIZE, s);
        ctx.text().draw(com.club.ui.Words.text(UNIT), unitX, numYTop + baseShift, TextStyle.of(Weight.MEDIUM, UNIT_SIZE * s, Color.scaleAlpha(HudPaint.secondary(), alpha)).effect(outline));
    }
}
