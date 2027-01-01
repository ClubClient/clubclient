package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.hud.HitDistanceTracker;
import com.club.ui.IconGlyph;
import com.club.ui.UiContext;
import com.club.ui.Words;
import com.club.ui.text.Weight;
import net.minecraft.client.MinecraftClient;

import java.util.Locale;

/** Local eye-to-box measurement. Server damage is not confirmed by an attack callback. */
public final class HitDistanceElement extends HudElement {
    static final String CLOVER_FIELD = "00.00";
    private double last = Double.NaN;
    private String reading;
    private String unit;
    private float number;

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
        double value = live ? HitDistanceTracker.distance() : 2.34;
        if (value != last) { last = value; reading = numberText(value); }
        unit = Words.text("blocks");
        if (clover()) {
            number = reserve(HudText.meterField(reading, CLOVER_FIELD));
            return HudText.meterSize(number, unit);
        }
        number = reserve(Math.max(HudText.width("0.00", Weight.SEMIBOLD, 10.5f),
                HudText.width(reading, Weight.SEMIBOLD, 10.5f)));
        return new int[]{(int)Math.ceil(number + 15 + HudText.measure(unit, Weight.MEDIUM, 9.2f)), 19};
    }

    public static String numberText(double d) { return String.format(Locale.ROOT, "%.2f", d); }

    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        if (clover()) {
            HudText.meter(ctx, ox, oy, IconGlyph.DISTANCE, reading, number, unit, s, readingAlpha(ctx));
            return;
        }
        HudText.valueAndUnit(ctx, ox + 6*s, oy + 9.5f*s, reading, number, 10.5f, unit, 9.2f, 3, s, readingAlpha(ctx));
    }
}
