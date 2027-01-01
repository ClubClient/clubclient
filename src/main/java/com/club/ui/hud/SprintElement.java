package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.modules.togglesprint.ToggleSprintModule;
import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.UiContext;
import com.club.ui.Words;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;
import com.club.ui.theme.Tokens;
import net.minecraft.client.MinecraftClient;

/** Toggle Sprint activity. */
public final class SprintElement extends HudElement {
    private static final float TEXT_SIZE = 10.2f;
    static final float CLOVER_TEXT = 8.5f;
    private static final float PAD_X = 6f, ICON = 12f;
    private final com.club.ui.motion.Transition run = new com.club.ui.motion.Transition(0, .16f, com.club.ui.motion.Curves.DECELERATE);
    private static final int CONTENT_H = 19;
    private static final String LABEL = "Sprint";
    private static final String READY = "Auto";
    private boolean running;
    private String label;
    private float cloverInset;

    public SprintElement() { super("sprint"); }
    @Override public String displayName() { return "Sprint"; }

    private ClubConfig.Hud h() { return ClubConfig.get().hud; }
    @Override public int   cfgX() { return h().sprintX; }
    @Override public int   cfgY() { return h().sprintY; }
    @Override public void  cfgX(int v) { h().sprintX = v; }
    @Override public void  cfgY(int v) { h().sprintY = v; }
    @Override public float cfgScale() { return h().sprintScale; }
    /** The HUD editor's "Enabled" row is the SINGLE owner of this flag (the module popover's duplicate
     *  "Indicator" toggle wrote to the same field from a second place). */
    @Override public boolean cfgEnabled() { return h().sprint; }

    /** Standalone fallback. The canvas can place it beside FPS once both readings are measured. */
    @Override public int autoX(MinecraftClient mc) { return mc != null ? CloverLayout.CORNER : -1; }
    @Override public int autoY(MinecraftClient mc) {
        if (!clover()) return 31;
        // The editor also shows a sample of the disabled FPS counter.
        boolean showFps = h().info || (mc != null && mc.currentScreen instanceof HudEditorScreen);
        return CloverLayout.CORNER + (showFps ? Math.round(CloverLayout.HEIGHT * h().infoScale) + 3 : 0);
    }

    /**
     * In-world the chip exists only while autosprint is actually DOING something — the module is on and is
     * not standing down. Owner: "если модуль выключен — спринта на экране вообще нет".
     *
     * <p>{@link ToggleSprintModule#active} is the right gate rather than the raw {@code enabled} flag,
     * because a module that is switched on but overruled by vanilla's own "Sprint: Toggle" is not doing
     * anything, and a chip for a feature that is doing nothing is the lie v0.1.2 shipped a fix for. That
     * case is not left silent: the module card carries the notice that says WHY it is idle, which is the one
     * surface with room for a sentence. The editor always shows the sample.
     */
    @Override public boolean hasContent(MinecraftClient mc) {
        return !live(mc) || ToggleSprintModule.active(mc);
    }

    @Override public int[] contentSize(MinecraftClient mc, boolean live) {
        running = live && mc.player.isSprinting();
        // The small status strip reserves a fixed width in either state. Keep the module's
        // full name in the catalogue and editor without spacing "Auto" for a six-letter word.
        String ready = Words.text(READY), active = Words.text(clover() ? "Run" : LABEL);
        label = running ? active : ready;
        if (clover()) {
            float readyWidth = HudText.measure(ready, Weight.CLOVER, CLOVER_TEXT);
            float activeWidth = HudText.measure(active, Weight.CLOVER, CLOVER_TEXT);
            int width = CloverLayout.sprintWidth(readyWidth, activeWidth);
            // Centre the arrows and word as one unit, keeping their gap constant.
            float ink = running ? activeWidth : readyWidth;
            cloverInset = (width - CloverLayout.SPRINT_TEXT_X - CloverLayout.RIGHT - ink) * .5f;
            return new int[]{width, CloverLayout.HEIGHT};
        }
        float w = 2 * PAD_X + ICON + Math.max(HudText.measure(ready, Weight.MEDIUM, TEXT_SIZE),
                HudText.measure(active, Weight.MEDIUM, TEXT_SIZE));
        return new int[]{Math.round(w), CONTENT_H};
    }

    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        // Draw the same translated state that set the bounds for this frame.
        boolean rose = clover();
        int primary = rose ? HudPaint.READING : Tokens.palette().textHi();
        float inkAlpha = readingAlpha(ctx);
        int col = Color.scaleAlpha(running ? primary : HudPaint.secondary(), inkAlpha);
        float size = rose ? CLOVER_TEXT : TEXT_SIZE;
        float height = rose ? CloverLayout.HEIGHT : CONTENT_H;
        Weight weight = rose ? Weight.CLOVER : Weight.MEDIUM;
        run.target(running ? 1 : 0, ctx.time());
        float phase = com.club.ui.motion.Curves.reducedMotion() ? run.target() : run.value(ctx.time());
        for (int i = 0; i < 2; i++) {
            float x = ox + (rose ? CloverLayout.LEFT + 1f + cloverInset + i * 3.5f + .65f * phase
                    : PAD_X + i * 3.8f + 1.4f * phase) * s;
            float y = oy + height * .5f * s;
            float d = (rose ? 2.5f : 3f) * s;
            float stroke = (rose ? 1f : 1.25f) * s;
            int tint = rose ? Color.lerp(HudPaint.MUTED, HudPaint.ACCENT, phase) : 0xFFFFB0CA;
            int color = Color.scaleAlpha(tint, alpha * (i == 0 ? .68f + phase * .32f : 1f));
            ctx.renderer().line(x, y - d, x + d * .94f, y, stroke, color);
            ctx.renderer().line(x + d * .94f, y, x, y + d, stroke, color);
        }
        float textX = rose ? CloverLayout.SPRINT_TEXT_X + cloverInset : PAD_X + ICON;
        float textY = rose ? HudText.cloverTop(ctx, oy + height * .5f * s, size, s)
                : oy + (height - Ui.text().lineHeight(weight, size)) * .5f * s;
        ctx.text().draw(label, ox + textX * s, textY,
                TextStyle.of(weight, size * s, col).effect(HudPaint.readingEffect(s, inkAlpha)));
    }
}
