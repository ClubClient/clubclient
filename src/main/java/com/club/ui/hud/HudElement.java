package com.club.ui.hud;

import com.club.ui.UiContext;
import com.club.ui.component.Component;
import com.club.ui.layout.Size;
import net.minecraft.client.MinecraftClient;

/** A HUD reading with saved coordinates, automatic placement and a scale. */
public abstract class HudElement extends Component {
    public final String id;
    protected HudElement(String id) { this.id = id; }

    protected float alpha = 1f;
    private boolean forceSample;

    private boolean wasVisible;
    private float appearAt;

    final float appearance(float now) {
        if (!wasVisible) { appearAt = now; wasVisible = true; }
        if (now - appearAt >= .12f || com.club.ui.motion.Curves.reducedMotion()) return 1f;
        return .62f + .38f * com.club.ui.motion.Curves.DECELERATE.apply((now - appearAt) / .12f);
    }

    final void hidden() { wasVisible = false; }
    public void setForceSample(boolean v) { this.forceSample = v; }

    /** Name used in the editor. */
    public abstract String displayName();

    // --- config binding (each concrete element wires these to ClubConfig.Hud) ---
    public abstract int   cfgX();
    public abstract int   cfgY();
    public abstract void  cfgX(int v);
    public abstract void  cfgY(int v);
    public abstract float cfgScale();
    public abstract boolean cfgEnabled();

    // --- auto-position (default: none; e.g. TargetElement centers on the crosshair) ---
    public int autoX(MinecraftClient mc) { return -1; }
    public int autoY(MinecraftClient mc) { return -1; }
    protected int autoX(MinecraftClient mc, int width) { return autoX(mc); }
    protected int autoY(MinecraftClient mc, int height) { return autoY(mc); }

    // --- content + paint (concrete elements implement) ---
    /** Unscaled {w,h} of the content for the given data mode (live vs representative sample). */
    public abstract int[] contentSize(MinecraftClient mc, boolean live);
    /** Draw content with its top-left at (ox,oy), every dimension multiplied by scale. */
    public abstract void paint(UiContext ctx, MinecraftClient mc, float ox, float oy, float scale, boolean live);

    // --- geometry (pure; unit-tested) ---
    /** {x, y, max(8,round(cw*scale)), max(8,round(ch*scale))} — ports legacy HudEditorScreen.scaledBox. */
    public static int[] scaledBox(int x, int y, int cw, int ch, float scale) {
        return new int[]{ x, y, Math.max(8, Math.round(cw * scale)), Math.max(8, Math.round(ch * scale)) };
    }

    /** Draw bounds for the current data, measured independently of the candidate position. */
    public int[] box(MinecraftClient mc) {
        int[] content = contentSize(mc, live(mc));
        int[] bounds = scaledBox(0, 0, content[0], content[1], cfgScale());
        bounds[0] = cfgX() >= 0 ? cfgX() : Math.max(0, autoX(mc, bounds[2]));
        bounds[1] = cfgY() >= 0 ? cfgY() : Math.max(0, autoY(mc, bounds[3]));
        if (mc != null && cfgX() >= 0) {
            var origins = com.club.config.ClubConfig.get().hud.origins;
            int base = origins.getOrDefault(id, 0);
            int screen = com.club.ui.ClubCanvas.widthI(mc);
            if (base > 0) bounds[0] += screen - base;
            if (base < 0) bounds[0] += Math.round((screen + base) / 2f);
        }
        return bounds;
    }

    /** Live data is used when a player exists AND we're not forcing sample (editor); otherwise sample data. */
    protected boolean live(MinecraftClient mc) { return !forceSample && mc != null && mc.player != null; }

    /** In-world (non-editor) visibility: an element with no real data hides instead of falling back to its
     *  editor sample. The editor always shows all elements (sample) so they stay positionable. Default: shown. */
    public boolean hasContent(MinecraftClient mc) { return true; }

    /** Separate instances in the search result use the editor data, without touching saved positions. */
    public final void preview(UiContext ctx, float cx, float cy, float maxWidth, float maxHeight) {
        var mc = MinecraftClient.getInstance();
        int[] size = contentSize(mc, false);
        if (size[0] <= 0 || size[1] <= 0) return;
        float scale = Math.min(1.25f, Math.min(maxWidth / size[0], maxHeight / size[1]));
        float w = size[0] * scale, h = size[1] * scale;
        float x = cx - w * .5f, y = cy - h * .5f;
        HudPaint.surface(ctx, x, y, w, h, scale, 1);
        paint(ctx, mc, x, y, scale, false);
    }

    @Override public Size measure(float availW, float availH) { return new Size(w, h); }

    @Override public void render(UiContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        float scale = cfgScale();
        if (!(this instanceof TargetElement))
            HudPaint.surface(ctx, x, y, w, h, scale, alpha);
        paint(ctx, mc, x, y, scale, live(mc));
    }
}
