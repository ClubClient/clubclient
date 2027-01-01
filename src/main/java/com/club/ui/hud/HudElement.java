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
    protected float backgroundAlpha() { return alpha; }

    // Shapes already inherit the renderer's opacity. Text and item sprites use their own batches.
    protected final float readingAlpha(UiContext ctx) {
        return alpha * ctx.renderer().currentOpacity();
    }
    private boolean forceSample;
    private float fittedScale = 1;
    private Object anchorProfile;
    private int originalWidth;
    private int generation = -1, lastTheme = -1;
    private float numberReserve;

    protected final float reserve(float measured) {
        int now = HudText.generation();
        int theme = com.club.config.ClubConfig.get().hud.style;
        if (now != generation || lastTheme != theme) { generation = now; lastTheme = theme; numberReserve = 0; }
        return numberReserve = Math.max(numberReserve, measured);
    }

    protected final boolean clover() { return com.club.config.ClubConfig.get().hud.style == 0; }
    final float effectiveScale() { return fittedScale; }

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
        HudText.generation();
        int[] content = contentSize(mc, live(mc));
        int screenWidth = com.club.ui.ClubCanvas.widthI(mc);
        int screenHeight = com.club.ui.ClubCanvas.heightI();
        fittedScale = fit(cfgScale(), content[0], content[1], screenWidth, screenHeight);
        int[] bounds = scaledBox(0, 0, content[0], content[1], fittedScale);
        bounds[0] = cfgX() >= 0 ? cfgX() : Math.max(0, autoX(mc, bounds[2]));
        bounds[1] = cfgY() >= 0 ? cfgY() : Math.max(0, autoY(mc, bounds[3]));
        if (mc != null && (cfgX() >= 0 || cfgY() >= 0)) {
            var origins = com.club.config.ClubConfig.get().hud.origins;
            if (anchorProfile != origins) { anchorProfile = origins; originalWidth = bounds[2]; }
            int base = origins.getOrDefault(id, 0);
            if (cfgX() >= 0) bounds[0] = anchored(cfgX(), base, screenWidth,
                    origins.getOrDefault(id + "W", originalWidth), bounds[2]);
            if (cfgY() >= 0) bounds[1] = anchored(cfgY(), origins.getOrDefault(id + "Y", 0), screenHeight,
                    origins.getOrDefault(id + "H", bounds[3]), bounds[3]);
        }
        return bounds;
    }

    // Existing profiles store a top-left corner and a signed canvas width. An explicit move
    // also remembers the box at placement so a later change of content keeps its anchor.
    static int anchored(int start, int base, int screen, int original, int current) {
        if (base == 0) return start;
        int change = screen - Math.abs(base) + original - current;
        return start + (base < 0 ? Math.round(change / 2f) : change);
    }

    static float fit(float requested, int w, int h, int screenW, int screenH) {
        return Math.min(requested, Math.min(Math.max(1, screenW - 2*HudSnap.MARGIN) / (float) Math.max(1, w),
                Math.max(1, screenH - 2*HudSnap.MARGIN) / (float) Math.max(1, h)));
    }

    protected boolean fromRight() {
        var base = com.club.config.ClubConfig.get().hud.origins.getOrDefault(id, 0);
        return base > 0 || cfgX() < 0 && (id.equals("effects") || id.equals("armor") && clover());
    }
    protected boolean fromBottom() {
        return com.club.config.ClubConfig.get().hud.origins.getOrDefault(id + "Y", 0) > 0
                || cfgY() < 0 && id.equals("armor");
    }

    /** Live data is used when a player exists AND we're not forcing sample (editor); otherwise sample data. */
    protected boolean live(MinecraftClient mc) { return !forceSample && mc != null && mc.player != null; }

    /** In-world (non-editor) visibility: an element with no real data hides instead of falling back to its
     *  editor sample. The editor always shows all elements (sample) so they stay positionable. Default: shown. */
    public boolean hasContent(MinecraftClient mc) { return true; }

    /** Separate instances in the search result use the editor data, without touching saved positions. */
    public final void preview(UiContext ctx, float cx, float cy, float maxWidth, float maxHeight) {
        var mc = MinecraftClient.getInstance();
        HudText.generation();
        int[] size = contentSize(mc, false);
        if (size[0] <= 0 || size[1] <= 0) return;
        float scale = Math.min(1.25f, Math.min(maxWidth / size[0], maxHeight / size[1]));
        float w = size[0] * scale, h = size[1] * scale;
        float x = cx - w * .5f, y = cy - h * .5f;
        if (!(this instanceof TargetElement)) HudPaint.surface(ctx, id, x, y, w, h, scale, 1, false);
        paint(ctx, mc, x, y, scale, false);
    }

    @Override public Size measure(float availW, float availH) { return new Size(w, h); }

    @Override public void render(UiContext ctx) {
        if (!(this instanceof TargetElement))
            HudPaint.surface(ctx, id, x, y, w, h, fittedScale, backgroundAlpha(), true);
        renderReading(ctx);
    }

    final void renderReading(UiContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        paint(ctx, mc, x, y, fittedScale, live(mc));
    }
}
