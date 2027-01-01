package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.UiContext;
import com.club.ui.text.Align;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;
import com.club.hud.HealthLabel;
import net.minecraft.client.MinecraftClient;

/** A single number below the reticle, with an editable position and scale. */
public final class TargetElement extends HudElement {
    private static final float FONT = 11.75f;
    private HealthLabel label;
    public TargetElement() { super("target"); }
    @Override public String displayName() { return "Target"; }

    private ClubConfig.Hud h() { return ClubConfig.get().hud; }
    @Override public int   cfgX() { return h().targetX; }
    @Override public int   cfgY() { return h().targetY; }
    @Override public void  cfgX(int v) { h().targetX = v; }
    @Override public void  cfgY(int v) { h().targetY = v; }
    @Override public float cfgScale() { return h().targetScale; }
    @Override public boolean cfgEnabled() { return h().target; }


    @Override protected int autoX(MinecraftClient mc, int w) {
        return (com.club.ui.ClubCanvas.widthI(mc) - w) / 2;
    }
    @Override protected int autoY(MinecraftClient mc, int height) {
        float scale = com.club.ui.ClubCanvas.scale(mc);
        int below = mc.options.getAttackIndicator().getValue() == net.minecraft.client.option.AttackIndicator.CROSSHAIR ? 15 : 8;
        return com.club.ui.ClubCanvas.heightI() / 2 + Math.round(below / scale);
    }
    @Override public boolean hasContent(MinecraftClient mc) {
        return !live(mc) || mc.currentScreen == null && com.club.hud.TargetHud.current() != null;
    }
    @Override public int[] contentSize(MinecraftClient mc, boolean live) {
        var entity = com.club.hud.TargetHud.current();
        label = !live ? HealthLabel.of(12, 20) : entity == null ? null : HealthLabel.of(entity.getHealth(), entity.getMaxHealth());
        float width = label == null ? 0 : Ui.text().width(Integer.toString(label.value()), Weight.HEALTH, FONT);
        return new int[]{Math.max(20, (int) Math.ceil(width / 2) * 2 + 4), 14};
    }
    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        if (label != null) drawHealth(ctx, label, ox + w * .5f, oy + h * .5f, s, alpha);
    }

    /** The preview and world draw the same run with a single, offset shadow. */
    public static void drawHealth(UiContext ctx, HealthLabel label, float cx, float cy, float scale, float alpha) {
        float size = FONT * scale;
        float top = cy - ctx.text().lineHeight(Weight.HEALTH, size) * .5f;
        ctx.text().draw(Integer.toString(label.value()), cx, top,
                TextStyle.of(Weight.HEALTH, size, Color.scaleAlpha(label.color(), alpha))
                        .align(Align.CENTER).effect(HudPaint.shadow(scale, alpha)));
    }

}
