package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.ui.IconGlyph;
import com.club.ui.UiContext;
import com.club.ui.text.Weight;
import net.minecraft.client.MinecraftClient;

/** Minecraft FPS. Native tabular digits keep the unit in place between updates. */
public final class InfoElement extends HudElement {
    static final String CLOVER_FIELD = "000";
    private String reading = "";
    private int previous = Integer.MIN_VALUE;
    private float number;

    public InfoElement() { super("info"); }
    @Override public String displayName() { return "FPS"; }

    private ClubConfig.Hud h() { return ClubConfig.get().hud; }
    @Override public int   cfgX() { return h().infoX; }
    @Override public int   cfgY() { return h().infoY; }
    @Override public void  cfgX(int v) { h().infoX = v; }
    @Override public void  cfgY(int v) { h().infoY = v; }
    @Override public float cfgScale() { return h().infoScale; }
    @Override public boolean cfgEnabled() { return h().info; }

    /** The game's own counter, printed as-is. A live 0 is a LEGAL reading — vanilla's counter is 0 until
     *  its first once-a-second update runs, and F3 says "0 fps" there too. It is printed, not hidden and
     *  not floored to 1: a number that cannot show zero cannot be caught being broken. (240 is the
     *  editor's sample; {@code live} is false only in the editor, never in-world.) */
    @Override public int[] contentSize(MinecraftClient mc, boolean live) {
        int value = live ? mc.getCurrentFps() : 240;
        if (previous != value) { previous = value; reading = Integer.toString(value); }
        if (clover()) {
            number = reserve(HudText.meterField(reading, CLOVER_FIELD));
            return HudText.meterSize(number, "FPS");
        }
        number = reserve(Math.max(HudText.width("888", Weight.SEMIBOLD, 11),
                HudText.width(reading, Weight.SEMIBOLD, 11)));
        return new int[]{(int)Math.ceil(number + 15 + HudText.measure("FPS", Weight.MEDIUM, 9.2f)), 19};
    }

    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        if (clover()) {
            HudText.meter(ctx, ox, oy, IconGlyph.LOGO, reading, number, "FPS", s, readingAlpha(ctx));
            return;
        }
        HudText.valueAndUnit(ctx, ox + 6*s, oy + 9.5f*s, reading, number, 11, "FPS", 9.2f, 3, s, readingAlpha(ctx));
    }
}
