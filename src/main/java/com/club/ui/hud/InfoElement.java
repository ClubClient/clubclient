package com.club.ui.hud;

import com.club.config.ClubConfig;
import com.club.ui.Color;
import com.club.ui.Ui;
import com.club.ui.IconGlyph;
import com.club.ui.UiContext;
import com.club.ui.text.TextStyle;
import com.club.ui.text.Weight;
import com.club.ui.theme.Tokens;
import net.minecraft.client.MinecraftClient;

/**
 * A compact reading of the same frame rate reported by Minecraft's debug overlay.
 *
 * <p><b>THE NUMBER IS VANILLA'S OWN, AND IT MUST STAY VANILLA'S.</b> {@code getCurrentFps()} reads the
 * static {@code MinecraftClient.currentFps} field. That field is not merely "a" frame counter — it is the
 * SAME int the game formats into {@code fpsDebugString} one statement later, inside the once-a-second block
 * at the bottom of {@code MinecraftClient.render()} ({@code currentFps = fpsCounter;} then
 * {@code fpsDebugString = String.format("%d fps T: …", currentFps, …)}), and {@code fpsDebugString} is what
 * the F3 overlay prints. So this chip and the debug overlay are the same integer BY CONSTRUCTION, changing
 * at the same instant. They cannot disagree by a digit. (Verified against the 1.21.1 bytecode, not from
 * memory — see the report for item 16.)
 *
 * <p>Which is the whole reason nothing else may ever feed this element. A smoothed value, a
 * {@code 1000/frame-time}, a {@link com.club.modules.perf.FrameStats} median — each is a DIFFERENT
 * definition of "fps", and each reads systematically HIGH against a frames-per-wall-second counter,
 * because each quietly discards the slow frames that a wall-clock second is forced to include. Putting
 * such a figure on screen beside the game's own, every frame, is this project's cardinal sin in its
 * purest form; it has already retracted three false numbers. The definition of THIS number, and the only
 * one it is allowed to have, is: <i>the frames the client completed during the last whole second</i>.
 */
public final class InfoElement extends HudElement {
    private static final float VALUE_SIZE = 11f, LABEL_SIZE = 9.2f;
    private static final int GAP = 3, PAD_X = 6, HEIGHT = 19;
    /** Width reserved for the value so 59↔240 doesn't shift the label every second. Three digits is the
     *  common case; a wider reading grows the reserve rather than overflowing it — see {@link #reserve}. */
    private static final String VALUE_RESERVE = "888";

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
    private static String fps(MinecraftClient mc, boolean live) { return (live && mc != null ? mc.getCurrentFps() : 240) + ""; }

    /** Keep the panel stable at up to three digits and expand for higher readings. */
    private static float reserve(MinecraftClient mc, boolean live) {
        return Math.max(HudText.width(VALUE_RESERVE, Weight.SEMIBOLD, VALUE_SIZE),
                        HudText.width(fps(mc, live), Weight.SEMIBOLD, VALUE_SIZE));
    }

    private int markWidth() {
        return cfgScale() >= .85f && h().style == 0 && IconGlyph.available() ? 20 : 0;
    }

    @Override public int[] contentSize(MinecraftClient mc, boolean live) {
        float w = reserve(mc, live) + GAP + Ui.text().width("FPS", Weight.MEDIUM, LABEL_SIZE);
        return new int[]{ (int) Math.ceil(w) + PAD_X * 2 + markWidth(), HEIGHT };
    }

    @Override public void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float s, boolean live) {
        // The value read too gray (owner). Nudged up from textMuted toward textHi — brighter, but a BLEND
        // rather than textHi itself, which would push aux FPS past the hero HP number and invert the HUD's
        // brightness order. Label stays faint, so the number-vs-label hierarchy holds.
        if (markWidth() != 0) {
            IconGlyph.LOGO.draw(ctx, ox + 5*s, oy + 2.5f*s, 14*s, Color.scaleAlpha(0xFFFFB0CA, alpha));
            HudPaint.divider(ctx, ox + 21.7f*s, oy + 4*s, .6f*s, (HEIGHT - 8)*s, alpha);
            ox += markWidth() * s;
        }
        int val = Color.scaleAlpha(Tokens.palette().textHi(), alpha);
        int lab = Color.scaleAlpha(HudPaint.secondary(), alpha);
        float reserve = reserve(mc, live);
        String v = fps(mc, live);
        float tw = HudText.width(v, Weight.SEMIBOLD, VALUE_SIZE);   // reserve >= tw by construction
        // Centre the complete number and label when the three-digit reserve is wider than the reading.
        float inset = (reserve - tw) * .5f;
        float dy = (HEIGHT - Ui.text().lineHeight(Weight.SEMIBOLD, VALUE_SIZE)) / 2;

        HudText.draw(ctx, v, ox + (PAD_X + inset) * s, oy + dy * s,
                TextStyle.of(Weight.SEMIBOLD, VALUE_SIZE * s, val).effect(HudPaint.readingEffect(s, alpha)), VALUE_SIZE, s);
        float labDy = Ui.text().ascent(Weight.SEMIBOLD, VALUE_SIZE) - Ui.text().ascent(Weight.MEDIUM, LABEL_SIZE);
        ctx.text().draw("FPS", ox + (PAD_X + reserve - inset + GAP) * s, oy + (dy + labDy) * s,
                TextStyle.of(Weight.MEDIUM, LABEL_SIZE * s, lab).effect(HudPaint.readingEffect(s, alpha)));
    }
}
