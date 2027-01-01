package com.club.ui.backend;

import com.club.ClubMod;
import com.club.ui.Axis;
import com.club.ui.Color;
import com.club.ui.Radii;
import com.club.ui.UiRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import org.joml.Matrix4f;

/**
 * UiRenderer implementation backed by the analytic SDF shader (UiShaders.SDF).
 *
 * <p>Design goals (Stage 1):</p>
 * <ul>
 *   <li>Allocation-free render path — no per-frame object allocation from our own code.</li>
 *   <li>Batching-ready — all quad emission funnelled through {@link #drawShapeQuad}.</li>
 *   <li>Full clip stack with nested intersection, backed by primitive arrays.</li>
 *   <li>GPU-first — AA, rounding, glow, gradient and shadow are shader-only.</li>
 *   <li>Resolution-independent ({@link #isResolutionIndependent()} returns {@code true}).</li>
 * </ul>
 *
 * <p>Known Stage-1 limitation: each shape issues one {@code Tessellator.begin()} / draw /
 * {@code BufferBuilder.end()} triple (immediate mode). This is the ONLY unavoidable
 * per-draw allocation in Stage 1 — it comes from Minecraft's own buffer API. See the
 * BATCHING SEAM comment in {@link #drawShapeQuad} for the future upgrade path.</p>
 */
public final class ModernBackend implements UiRenderer {

    // -------------------------------------------------------------------------
    // Shader supplier cached ONCE — no lambda allocation per draw call.
    // -------------------------------------------------------------------------
    private final java.util.function.Supplier<ShaderProgram> sdfSupplier = () -> UiShaders.SDF;

    // -------------------------------------------------------------------------
    // Fail-safe barrier — mirrors ModernText.broken / healthy().
    // -------------------------------------------------------------------------

    /** Set to true on the first unrecoverable GL error; subsequent draw calls short-circuit. */
    private boolean broken;

    /** Returns false if this instance has encountered an unrecoverable error. */
    public boolean healthy() { return !broken; }

    // -------------------------------------------------------------------------
    // Per-frame state
    // -------------------------------------------------------------------------
    private DrawContext ctx;
    /** Profiler: shape draw calls submitted since the last reset (see HudManager.profile). */
    public static int DRAWS;
    /** Profiler split: how many of DRAWS were shape batches vs text runs. */
    public static int SHAPE_DRAWS, TEXT_DRAWS;

    private double frameScale = 1.0;
    private int frameFbHeight = 0;
    /** Minecraft GUI units per CALLER unit (1 = the caller draws in MC units). See Ui.beginFrame(ctx, k). */
    private float unitK = 1f;
    public void unitScale(float k) { this.unitK = (k > 0f) ? k : 1f; }

    // -------------------------------------------------------------------------
    // Opacity stack — primitive flat array, no boxing/allocation per push.
    // Stores the ACCUMULATED multiplier at each depth level.
    // -------------------------------------------------------------------------
    private static final int MAX_STACK = 64;
    private final float[] opacityStack = new float[MAX_STACK];
    private int opacityTop = 0;   // points to next free slot (0 == empty)

    // -------------------------------------------------------------------------
    // Clip stack — primitive flat array: [x, y, w, h, radius] per entry.
    // Nested clips INTERSECT with their parent. radius is stored for future
    // rounded-clip shader mask support (Stage 1 applies GL scissor rect only).
    // -------------------------------------------------------------------------
    private static final int CLIP_STRIDE = 5;               // fields per clip entry
    private final float[] clipStack = new float[MAX_STACK * CLIP_STRIDE];
    private int clipTop = 0;   // number of active clip entries

    // -------------------------------------------------------------------------
    // Frame lifecycle
    // -------------------------------------------------------------------------

    /**
     * Call once per frame before issuing any draw commands.
     * Resets opacity to 1.0 and discards any leftover clip entries.
     */
    public void begin(DrawContext drawContext) {
        flush(); Backends.MODERN_T.flush();   // a pass that forgot to end itself must not bleed into the next
        this.ctx = drawContext;
        // Only clear a scissor that we actually left open from a prior frame; do NOT clobber
        // an external (HUD / other-mod) scissor when modern shapes are idle.
        if (clipTop > 0) RenderSystem.disableScissor();
        opacityTop = 0;
        clipTop = 0;
        net.minecraft.client.util.Window win = MinecraftClient.getInstance().getWindow();
        frameScale = win.getScaleFactor();
        frameFbHeight = win.getFramebufferHeight();
    }

    // -------------------------------------------------------------------------
    // UiRenderer — meta
    // -------------------------------------------------------------------------

    @Override
    public boolean isResolutionIndependent() { return true; }

    // -------------------------------------------------------------------------
    // UiRenderer — solid shapes
    // -------------------------------------------------------------------------

    @Override
    public void rect(float x, float y, float w, float h, int color) {
        // A rect thin enough to be a LINE — a separator, the panel rule, one of the footer chevron's four
        // stacked bars — is snapped to whole device pixels; see Ui.snapPx for why only hairlines are.
        // Anything wider keeps its exact fractional geometry, because moving a card is a layout change and
        // the design is frozen. ModernShapes.rect does the same on 1.21.5+ — they must agree.
        if (w > 0f && h > 0f && (com.club.ui.Ui.isHairline(w) || com.club.ui.Ui.isHairline(h))) {
            float x0 = com.club.ui.Ui.snapPx(x), y0 = com.club.ui.Ui.snapPx(y);
            float x1 = com.club.ui.Ui.snapPx(x + w), y1 = com.club.ui.Ui.snapPx(y + h);
            float px = com.club.ui.Ui.onePx();
            if (x1 - x0 < px) x1 = x0 + px;   // rounding may never DELETE a line
            if (y1 - y0 < px) y1 = y0 + px;
            shapeWithRadii(x0, y0, x1 - x0, y1 - y0, 0f, 0f, 0f, 0f, 0f, MODE_FILL, color, color, 0, 0f, 0f);
            return;
        }
        // Routes through primitive-radii overload — no Radii record allocation.
        shapeWithRadii(x, y, w, h, 0f, 0f, 0f, 0f, 0f, MODE_FILL, color, color, 0, 0f, 0f);
    }

    @Override
    public void roundedRect(float x, float y, float w, float h, float radius, int color) {
        // Routes through primitive-radii overload — no Radii record allocation.
        shapeWithRadii(x, y, w, h, radius, radius, radius, radius, 0f, MODE_FILL, color, color, 0, 0f, 0f);
    }

    @Override
    public void roundedRect(float x, float y, float w, float h, Radii radii, int color) {
        // Caller owns the Radii record; we just unpack the four floats — no new alloc.
        shapeWithRadii(x, y, w, h, radii.tl(), radii.tr(), radii.br(), radii.bl(), 0f,
                MODE_FILL, color, color, 0, 0f, 0f);
    }

    @Override
    public void border(float x, float y, float w, float h, float radius, float thickness, int color) {
        // Every border in the menu is a hairline (1 unit for cards and the frame, 1.5 for the focus ring,
        // 1.6 for the "no settings" outline), and a hairline's sub-pixel phase IS its appearance. Snap the
        // ring's outer edge and its width to whole device pixels so the four cards in a row stop rendering
        // at four different weights. Twin of ModernShapes.border.
        if (com.club.ui.Ui.isHairline(thickness) && w > 0f && h > 0f) {
            float x0 = com.club.ui.Ui.snapPx(x), y0 = com.club.ui.Ui.snapPx(y);
            float x1 = com.club.ui.Ui.snapPx(x + w), y1 = com.club.ui.Ui.snapPx(y + h);
            float px = com.club.ui.Ui.onePx();
            if (x1 - x0 < px) x1 = x0 + px;
            if (y1 - y0 < px) y1 = y0 + px;
            shapeWithRadii(x0, y0, x1 - x0, y1 - y0, radius, radius, radius, radius, 0f,
                    MODE_BORDER, color, color, 0, 0f, Math.max(com.club.ui.Ui.snapThickness(thickness), 1e-4f));
            return;
        }
        shapeWithRadii(x, y, w, h, radius, radius, radius, radius, 0f,
                MODE_BORDER, color, color, 0, 0f, Math.max(thickness, 1e-4f));
    }

    @Override
    public void circle(float cx, float cy, float r, int color) {
        // A circle is a fully-rounded rect; routes through primitive overload (no Radii alloc).
        shapeWithRadii(cx - r, cy - r, r * 2f, r * 2f, r, r, r, r, 0f,
                MODE_FILL, color, color, 0, 0f, 0f);
    }

    // -------------------------------------------------------------------------
    // UiRenderer — gradient
    // -------------------------------------------------------------------------

    @Override
    public void gradient(float x, float y, float w, float h, float radius,
                         int colorA, int colorB, Axis axis) {
        int gradAxis = axis.ordinal();
        shapeWithRadii(x, y, w, h, radius, radius, radius, radius, 0f,
                MODE_GRADIENT, colorA, colorB, gradAxis, 0f, 0f);
    }

    @Override public void verticalSlice(float x, float y, float w, float h, float radius,
                                        float left, float right, int top, int bottom) {
        if (broken || ctx == null || right <= left || h <= 0 || !UiShaders.ready()) return;
        float opacity = currentOpacity();
        drawShapeQuad(left, y, right, y + h, x + w * .5f, y + h * .5f, w * .5f, h * .5f,
                radius, radius, radius, radius, MODE_GRADIENT, Axis.VERTICAL.ordinal(), 1e-4f, 1e-4f,
                Color.scaleAlpha(top, opacity), Color.scaleAlpha(bottom, opacity));
    }

    // -------------------------------------------------------------------------
    // UiRenderer — glow / shadow  (GPU-only via shader Mode = glow)
    // -------------------------------------------------------------------------

    @Override
    public void softGradient(float x, float y, float w, float h, float radius, float feather, int a, int b) {
        shapeWithRadii(x, y, w, h, radius, radius, radius, radius, feather,
                MODE_GLOW, a, b, Axis.DIAGONAL.ordinal(), feather, 0f);
    }

    @Override
    public void cloverShadow(float x, float y, float w, float h, float scale, int tint) {
        float r = 5.5f * scale;
        shapeWithRadii(x, y, w, h, r, r, r, r, 9f * scale,
                MODE_CLOVER_SHADOW, tint, tint, 0, 0f, 0f);
    }

    @Override
    public void glow(float x, float y, float w, float h, float radius, float size, int color) {
        // Expand quad by `size` on each side so the falloff has space.
        shapeWithRadii(x, y, w, h, radius, radius, radius, radius, size,
                MODE_GLOW, color, color, 0, size, 0f);
    }

    @Override
    public void shadow(float x, float y, float w, float h, float radius,
                       float dx, float dy, float blur, int color) {
        // Shadow = offset soft glow: shift origin by (dx,dy), blur via feather.
        // TODO: shader Mode_SHADOW with per-axis offset uniforms for non-uniform shadows.
        shapeWithRadii(x + dx, y + dy, w, h, radius, radius, radius, radius, blur,
                MODE_GLOW, color, color, 0, blur, 0f);
    }

    // -------------------------------------------------------------------------
    // UiRenderer — line
    // -------------------------------------------------------------------------

    @Override
    public void line(float x1, float y1, float x2, float y2, float thickness, int color) {
        // Axis-aligned fast paths — route through primitive-radii overload (no Radii alloc).
        if (y1 == y2) {
            // Horizontal
            shapeWithRadii(Math.min(x1, x2), y1 - thickness * 0.5f,
                    Math.abs(x2 - x1), thickness,
                    0f, 0f, 0f, 0f, 0f, MODE_FILL, color, color, 0, 0f, 0f);
            return;
        }
        if (x1 == x2) {
            // Vertical
            shapeWithRadii(x1 - thickness * 0.5f, Math.min(y1, y2),
                    thickness, Math.abs(y2 - y1),
                    0f, 0f, 0f, 0f, 0f, MODE_FILL, color, color, 0, 0f, 0f);
            return;
        }
        // General diagonal: a real rotated capsule. We rotate the matrix about the line's midpoint and draw an
        // ordinary axis-aligned rounded rect (radius = half-thickness → round caps). Only the screen VERTICES
        // rotate; the shader's localPos stays axis-aligned, so the rounded-box SDF is exact and its
        // fwidth-based AA adapts to the rotation on its own — no shader change, no manual capsule maths, and it
        // still rides the shape batch (each quad bakes its own matrix). Rounded caps extend half-thickness past
        // the endpoints, matching stroke-linecap: round.
        if (broken || ctx == null) return;
        float dx = x2 - x1, dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-4f) return;
        float mx = (x1 + x2) * 0.5f, my = (y1 + y2) * 0.5f, rad = thickness * 0.5f;
        com.club.compat.Mtx.push(ctx);
        try {
            com.club.compat.Mtx.translate(ctx, mx, my);
            com.club.compat.Mtx.rotateZ(ctx, (float) Math.atan2(dy, dx));
            com.club.compat.Mtx.translate(ctx, -mx, -my);
            // A batched quad bakes the CURRENT matrix into its vertices at emit, so the rotation is captured
            // here and the pop below can't undo it.
            roundedRect(mx - (len + thickness) * 0.5f, my - rad, len + thickness, thickness, rad, color);
        } finally {
            com.club.compat.Mtx.pop(ctx);   // ALWAYS balance the stack — a throw here would otherwise corrupt every later draw
        }
    }

    // -------------------------------------------------------------------------
    // UiRenderer — clip stack
    // -------------------------------------------------------------------------

    @Override
    public void pushClip(float x, float y, float w, float h) {
        pushClipEntry(x, y, w, h, 0f);
    }

    @Override
    public void pushRoundedClip(float x, float y, float w, float h, float radius) {
        // TODO rounded clip: Stage 1 applies rectangular GL scissor only; the radius
        // is stored so a future shader-mask pass can honour it without API changes.
        pushClipEntry(x, y, w, h, radius);
    }

    @Override
    public void popClip() {
        if (clipTop == 0) return;
        // Icons batch across text and shapes, but NEVER across a scissor: a queued sprite must not escape
        // the rectangle it was drawn inside (Stage 67).
        flush(); Backends.MODERN_T.flush(); IconBatch.flush();   // queued draws belong to the clip about to be popped
        --clipTop;
        if (clipTop == 0) {
            RenderSystem.disableScissor();
        } else {
            // Re-apply the now-top entry.
            applyTopScissor();
        }
    }

    // -------------------------------------------------------------------------
    // UiRenderer — opacity stack
    // -------------------------------------------------------------------------

    /** Logged once when the opacity stack overflows, then suppressed to avoid log spam. */
    private boolean opacityOverflowWarned;

    @Override
    public void pushOpacity(float multiplier) {
        float clamped = Math.max(0f, Math.min(1f, multiplier));
        float current = (opacityTop == 0) ? 1f : opacityStack[opacityTop - 1];
        if (opacityTop < MAX_STACK) {
            opacityStack[opacityTop++] = current * clamped;
        } else if (!opacityOverflowWarned) {
            opacityOverflowWarned = true;
            // WARN, not ERROR: nothing is broken, but something IS drawn wrong (this subtree keeps the outer
            // opacity instead of fading), and only an unbalanced push/pop in our own UI code can cause it.
            ClubMod.LOGGER.warn("[Club] UI opacity stack overflow at depth {} — push dropped, this draw uses the "
                    + "outer opacity. A pushOpacity is missing its popOpacity.", MAX_STACK);
        }
    }

    @Override
    public void popOpacity() {
        if (opacityTop > 0) --opacityTop;
    }

    // =========================================================================
    // INTERNAL IMPLEMENTATION
    // =========================================================================

    // Shader mode constants matching the SDF shader's Mode uniform.
    private static final int MODE_FILL     = 0;
    private static final int MODE_BORDER   = 1;
    private static final int MODE_GLOW     = 2;
    private static final int MODE_GRADIENT = 3;
    private static final int MODE_CLOVER_SHADOW = 4;

    /** Returns the current accumulated opacity (1.0 when stack is empty). */
    @Override public float currentOpacity() {
        return (opacityTop == 0) ? 1f : opacityStack[opacityTop - 1];
    }

    /**
     * Core shape dispatcher — all public shape methods ultimately reach here.
     *
     * <p>Parameters:</p>
     * <ul>
     *   <li>{@code rtl/rtr/rbr/rbl} — per-corner radii in GUI pixels (no Radii alloc).</li>
     *   <li>{@code pad} — extra quad expansion for glow falloff.</li>
     *   <li>{@code mode} — shader Mode uniform (fill/border/glow/gradient).</li>
     *   <li>{@code colorA/colorB} — ARGB; colorB = colorA for non-gradient shapes.</li>
     *   <li>{@code gradAxis} — 0=horizontal, 1=vertical (gradient only).</li>
     *   <li>{@code feather} — AA/glow softness radius.</li>
     *   <li>{@code thickness} — border thickness.</li>
     * </ul>
     */
    private void shapeWithRadii(float x, float y, float w, float h,
                                float rtl, float rtr, float rbr, float rbl,
                                float pad, int mode,
                                int colorA, int colorB, int gradAxis,
                                float feather, float thickness) {
        // Profiler seam (Stage 65): every shape in the HUD passes here, so this is the one place that can
        // say how much of BUILD is shapes. Free when no measurement window is open.
        boolean prof = com.club.modules.perf.HudProfiler.armed();
        long t0 = prof ? System.nanoTime() : 0L;
        try {
            shapeWithRadii0(x, y, w, h, rtl, rtr, rbr, rbl, pad, mode, colorA, colorB, gradAxis, feather, thickness);
        } finally {
            if (prof) com.club.modules.perf.HudProfiler.addShapeNs(System.nanoTime() - t0);
        }
    }

    private void shapeWithRadii0(float x, float y, float w, float h,
                                 float rtl, float rtr, float rbr, float rbl,
                                 float pad, int mode,
                                 int colorA, int colorB, int gradAxis,
                                 float feather, float thickness) {
        if (broken || ctx == null || w <= 0 || h <= 0 || !UiShaders.ready()) return;

        // Apply current accumulated opacity to both colors — pure int arithmetic, no alloc.
        float opacity = currentOpacity();
        int ca = Color.scaleAlpha(colorA, opacity);
        int cb = Color.scaleAlpha(colorB, opacity);

        float halfW = w * 0.5f;
        float halfH = h * 0.5f;

        // Expanded quad bounds (adds padding for glow/shadow falloff).
        float qx0 = x - pad;
        float qy0 = y - pad;
        float qx1 = x + w + pad;
        float qy1 = y + h + pad;

        // Texture coords = position relative to shape center (used as local SDF coords).
        float cx = x + halfW;
        float cy = y + halfH;

        // Order proof (Stage 67): the SHAPE's own rect, not the padded quad — the padding is glow falloff
        // and draws nothing. Recorded in pose space so it is comparable with the text and icon boxes.
        if (com.club.modules.perf.DrawBoxes.recording && ctx != null) {
            var mt = com.club.compat.Mtx.model(ctx);
            com.club.modules.perf.DrawBoxes.add(com.club.modules.perf.DrawBoxes.SHAPE,
                    mt.m00() * x + mt.m10() * y + mt.m30(), mt.m01() * x + mt.m11() * y + mt.m31(),
                    mt.m00() * (x + w) + mt.m10() * (y + h) + mt.m30(),
                    mt.m01() * (x + w) + mt.m11() * (y + h) + mt.m31());
        }

        // Upload uniforms then emit one quad.
        drawShapeQuad(qx0, qy0, qx1, qy1, cx, cy,
                halfW, halfH,
                rtl, rtr, rbr, rbl,
                mode, gradAxis,
                Math.max(feather, 1e-4f), Math.max(thickness, 1e-4f),
                ca, cb);
    }

    /**
     * Emits a single quad via Tessellator after setting all SDF shader uniforms.
     *
     * <p>BATCHING SEAM: In Stage 2, replace this method body with an accumulator:
     * move per-shape data (HalfSize, CornerRadii, Mode, ColorA, ColorB, etc.) from
     * uniforms into vertex attributes; accumulate many quads; call
     * {@code BufferRenderer.drawWithGlobalProgram(bb.end())} once per flush.
     * The public UiRenderer API does not change — only this method's internals.</p>
     *
     * <p>Stage-1 known allocation: {@code Tessellator.getInstance().begin(...)} and
     * {@code bb.end()} allocate a {@code BuiltBuffer} per call — this is Minecraft's
     * own immediate-mode API and cannot be avoided without a custom BufferBuilder
     * pre-allocated outside Minecraft's Tessellator. Deferred to Stage 2.</p>
     */
    // =========================================================================
    // BATCHING (Stage 61)
    // =========================================================================
    // The seam above was real: one GL draw per shape cost ~23 us EACH in submission overhead — 42
    // shapes of HUD = ~1.1 ms a frame, all of it Minecraft's immediate-mode buffer + uniform upload
    // path, none of it pixels. A plain rounded rect (fill or border, one radius) now carries its own
    // half-size / radius / thickness on its VERTICES (see ui_sdf_batch), so the whole frame's shapes
    // ride ONE buffer and ONE draw. Everything the batch shader can't express — gradients, glow and
    // shadow, per-corner radii — still takes the old one-draw path, unchanged and pixel-identical.
    //
    // ORDER IS THE WHOLE GAME HERE. Accumulated quads are pending GL work, so the batch MUST be
    // flushed before anything that would otherwise be drawn underneath it or clipped differently:
    //   • before any text/icon draw  (ModernText.draw calls flush)
    //   • before the scissor changes (push/popClip)
    //   • before a slow-path shape   (it draws immediately)
    //   • at the end of the pass     (Ui.endFrame — a missed one means shapes never appear)

    // Fixed point of the per-vertex params — SHORT carriers (max 32767), so the scale sets both the
    // precision and the ceiling. Half-size needs the range (a full-screen rect on a big display), radius
    // and thickness need the precision (they set where the SDF edge lands).
    private static final float SIZE_SCALE = 32f;    // 1/32 px, up to ~1023 px half-size
    private static final float EDGE_SCALE = 64f;    // 1/64 px, up to ~511 px radius
    private static final int BATCH_BYTES = 1 << 20;

    private final java.util.function.Supplier<ShaderProgram> batchSupplier = () -> UiShaders.SDF_BATCH;
    private final java.util.function.Supplier<ShaderProgram> glassSupplier = () -> UiShaders.GLASS;
    private net.minecraft.client.util.BufferAllocator batchAlloc;
    private BufferBuilder batch;
    private int batchQuads;

    /** True when the shape can ride the batch shader (fill/border, single radius, no glow/gradient). */
    private static boolean batchable(int mode, float rtl, float rtr, float rbr, float rbl) {
        return (mode == MODE_FILL || mode == MODE_BORDER) && rtl == rtr && rtr == rbr && rbr == rbl;
    }

    @Override public void backdrop(float x, float y, float w, float h, float radius, float blur, float alpha) {
        float opacity = alpha * currentOpacity();
        if (broken || ctx == null || UiShaders.GLASS == null || opacity <= 0 || w >= 2048 || h >= 2048) return;
        flush();
        Backends.MODERN_T.flush();
        IconBatch.flush();
        var scene = GlassBackdrop.capture(ctx, x, y, w, h, blur);
        if (scene == null) return;
        batchQuad(x, y, x + w, y + h, x + w / 2, y + h / 2, w / 2, h / 2,
                radius, blur, Color.scaleAlpha(0xFFFFFFFF, opacity));
        int previous = RenderSystem.getShaderTexture(0);
        try {
            RenderSystem.setShaderTexture(0, scene.getColorAttachment());
            submit(true);
        } finally {
            RenderSystem.setShaderTexture(0, previous);
        }
    }

    /** Submits everything accumulated so far. Safe to call at any time; a no-op when empty. */
    public void flush() { submit(false); }

    private void submit(boolean glass) {
        if (batch == null) return;
        BufferBuilder bb = batch;
        batch = null;
        int quads = batchQuads;
        batchQuads = 0;
        if (quads == 0) { bb.endNullable(); return; }
        try {
            net.minecraft.client.render.BuiltBuffer built = bb.endNullable();
            if (built == null) return;
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShader(glass ? glassSupplier : batchSupplier);
            BufferRenderer.drawWithGlobalProgram(built);
            RenderSystem.enableCull();
            DRAWS++; SHAPE_DRAWS++;
        } catch (Exception e) {
            if (glass) {
                RenderSystem.enableCull();
                GlassBackdrop.unavailable(e);
                return;
            }
            broken = true;
            // ERROR: this demotes the WHOLE UI to the LEGACY backend for the rest of the session (Ui.backend()
            // reads healthy()). LegacyNotice reports THAT the UI is degraded; only this line can say WHY, so
            // the throwable belongs here. Fires at most once — `broken` short-circuits every later draw.
            ClubMod.LOGGER.error("[Club] MODERN batched shapes failed — UI falls back to LEGACY for the rest of "
                    + "the session", e);
        }
    }

    private void batchQuad(float qx0, float qy0, float qx1, float qy1,
                           float cx, float cy, float halfW, float halfH,
                           float radius, float thickness, int colorA) {
        if (batchAlloc == null) batchAlloc = new net.minecraft.client.util.BufferAllocator(BATCH_BYTES);
        if (batch == null) {
            Backends.MODERN_T.flush();   // queued glyphs belong UNDER this shape — keep painter's order
            batch = new BufferBuilder(batchAlloc, VertexFormat.DrawMode.QUADS, UiShaders.SHAPE_FORMAT);
            batchQuads = 0;
        }
        int r = (colorA >>> 16) & 0xFF, g = (colorA >>> 8) & 0xFF, b = colorA & 0xFF, a = (colorA >>> 24) & 0xFF;
        int hw = Math.round(halfW * SIZE_SCALE), hh = Math.round(halfH * SIZE_SCALE);
        int rr = Math.round(radius * EDGE_SCALE);
        // thickness > 0 is what tells the shader "this is a BORDER". A hairline (the 1e-4 floor the API
        // applies) would round to 0 and silently become a FILLED shape — so a border always keeps at
        // least one unit of thickness.
        int th = thickness > 0f ? Math.max(1, Math.round(thickness * EDGE_SCALE)) : 0;
        // SHORT carriers: a shape too big to encode falls back to the one-draw path (correct, just slower).
        if (hw > Short.MAX_VALUE || hh > Short.MAX_VALUE || rr > Short.MAX_VALUE || th > Short.MAX_VALUE) {
            flush();
            drawShapeQuadDirect(qx0, qy0, qx1, qy1, cx, cy, halfW, halfH, radius, radius, radius, radius,
                    thickness > 0f ? MODE_BORDER : MODE_FILL, 0, 1e-4f, Math.max(thickness, 1e-4f), colorA, colorA);
            return;
        }
        Matrix4f mat = com.club.compat.Mtx.model(ctx);
        batchVertex(mat, qx0, qy0, cx, cy, r, g, b, a, hw, hh, rr, th);
        batchVertex(mat, qx0, qy1, cx, cy, r, g, b, a, hw, hh, rr, th);
        batchVertex(mat, qx1, qy1, cx, cy, r, g, b, a, hw, hh, rr, th);
        batchVertex(mat, qx1, qy0, cx, cy, r, g, b, a, hw, hh, rr, th);
        batchQuads++;
    }

    private void batchVertex(Matrix4f mat, float x, float y, float cx, float cy,
                             int r, int g, int b, int a, int hw, int hh, int rr, int th) {
        batch.vertex(mat, x, y, 0f)
             .color(r, g, b, a)
             .texture(x - cx, y - cy)
             .overlay(hw, hh)
             .light(rr, th);
    }

    private void drawShapeQuad(float qx0, float qy0, float qx1, float qy1,
                               float cx, float cy,
                               float halfW, float halfH,
                               float rtl, float rtr, float rbr, float rbl,
                               int mode, int gradAxis,
                               float feather, float thickness,
                               int colorA, int colorB) {
        if (batchable(mode, rtl, rtr, rbr, rbl)) {
            batchQuad(qx0, qy0, qx1, qy1, cx, cy, halfW, halfH, rtl,
                      mode == MODE_BORDER ? thickness : 0f, colorA);
            return;
        }
        flush();   // the slow path draws NOW — anything queued must land underneath it first
        drawShapeQuadDirect(qx0, qy0, qx1, qy1, cx, cy, halfW, halfH, rtl, rtr, rbr, rbl,
                mode, gradAxis, feather, thickness, colorA, colorB);
    }

    private void drawShapeQuadDirect(float qx0, float qy0, float qx1, float qy1,
                                     float cx, float cy,
                                     float halfW, float halfH,
                                     float rtl, float rtr, float rbr, float rbl,
                                     int mode, int gradAxis,
                                     float feather, float thickness,
                                     int colorA, int colorB) {
        Backends.MODERN_T.flush();   // queued glyphs belong UNDER this shape — keep painter's order
        try {
            ShaderProgram shader = UiShaders.SDF;

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShader(sdfSupplier);   // cached supplier — no lambda alloc

            // Set uniforms.
            setUniform2f(shader, "HalfSize",     halfW, halfH);
            setUniform4f(shader, "CornerRadii",  rtl, rtr, rbr, rbl);
            setUniformI (shader, "Mode",         mode);
            setUniformI (shader, "GradAxis",     gradAxis);
            setUniform1f(shader, "Feather",      feather);
            setUniform1f(shader, "Thickness",    thickness);
            setUniformColor(shader, "ColorB",    colorB);

            // Decompose colorA into RGBA bytes for vertex color — pure int ops, no alloc.
            int r = (colorA >>> 16) & 0xFF;
            int g = (colorA >>>  8) & 0xFF;
            int b =  colorA         & 0xFF;
            int a = (colorA >>> 24) & 0xFF;

            Matrix4f mat = com.club.compat.Mtx.model(ctx);

            // Stage-1 immediate mode: one begin/end per shape (unavoidable with Tessellator API).
            // BATCHING SEAM: accumulate vertex data here instead of submitting immediately.
            BufferBuilder bb = Tessellator.getInstance().begin(
                    VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            bb.vertex(mat, qx0, qy0, 0f).texture(qx0 - cx, qy0 - cy).color(r, g, b, a);
            bb.vertex(mat, qx0, qy1, 0f).texture(qx0 - cx, qy1 - cy).color(r, g, b, a);
            bb.vertex(mat, qx1, qy1, 0f).texture(qx1 - cx, qy1 - cy).color(r, g, b, a);
            bb.vertex(mat, qx1, qy0, 0f).texture(qx1 - cx, qy0 - cy).color(r, g, b, a);
            BufferRenderer.drawWithGlobalProgram(bb.end());
            DRAWS++; SHAPE_DRAWS++;   // profiler: one draw call per shape — see HudManager.profile

            RenderSystem.enableCull();
        } catch (Exception e) {
            broken = true;
            // ERROR, same reason as the batch path above: the UI is on LEGACY from here on, and this is the
            // only place that knows what actually failed.
            ClubMod.LOGGER.error("[Club] MODERN shape draw failed — UI falls back to LEGACY for the rest of "
                    + "the session", e);
        }
    }

    // -------------------------------------------------------------------------
    // Clip stack helpers
    // -------------------------------------------------------------------------

    /** Logged once when the clip stack overflows, then suppressed to avoid log spam. */
    private boolean clipOverflowWarned;

    /**
     * Pushes a new clip, intersecting with the current top entry if one exists.
     * Intersection ensures that nested clips only ever narrow the visible region.
     */
    private void pushClipEntry(float x, float y, float w, float h, float radius) {
        if (clipTop >= MAX_STACK) {
            if (!clipOverflowWarned) {
                clipOverflowWarned = true;
                // WARN: the scissor is left where it was, so the draw is clipped by the OUTER rectangle
                // rather than the narrower one it asked for — wrong pixels, but nothing is destroyed.
                // (The caller's matching popClip will still pop, so the stack also drifts by one from here
                // on. Not repaired: at 64 levels of nesting the UI has a worse problem than this line.)
                ClubMod.LOGGER.warn("[Club] UI clip stack overflow at depth {} — push dropped, this draw stays "
                        + "clipped to the outer rectangle. A pushClip is missing its popClip.", MAX_STACK);
            }
            return;
        }
        flush(); Backends.MODERN_T.flush(); IconBatch.flush();   // queued draws belong to the OUTER clip — out before we narrow the scissor

        float nx, ny, nw, nh;
        if (clipTop > 0) {
            // Intersect with current top.
            int base = (clipTop - 1) * CLIP_STRIDE;
            float px  = clipStack[base];
            float py  = clipStack[base + 1];
            float pw  = clipStack[base + 2];
            float ph  = clipStack[base + 3];

            nx = Math.max(x, px);
            ny = Math.max(y, py);
            nw = Math.max(0f, Math.min(x + w, px + pw) - nx);
            nh = Math.max(0f, Math.min(y + h, py + ph) - ny);
        } else {
            nx = x; ny = y; nw = w; nh = h;
        }

        int base = clipTop * CLIP_STRIDE;
        clipStack[base]     = nx;
        clipStack[base + 1] = ny;
        clipStack[base + 2] = nw;
        clipStack[base + 3] = nh;
        clipStack[base + 4] = radius;   // stored for future rounded-clip shader support
        ++clipTop;

        applyTopScissor();
    }

    /** Converts the top clip entry to framebuffer pixels and enables GL scissor. */
    private void applyTopScissor() {
        if (clipTop == 0) return;
        int base = (clipTop - 1) * CLIP_STRIDE;
        float x = clipStack[base];
        float y = clipStack[base + 1];
        float w = clipStack[base + 2];
        float h = clipStack[base + 3];
        // radius stored at [base+4] — used by future rounded-clip shader mask; ignored here.

        // Caller-unit → framebuffer pixel conversion; GL scissor origin is bottom-left. unitK folds in a
        // caller that draws in its own scaled space (the Club menu's fixed canvas): the shapes ride the
        // matrix, but the scissor is set in raw framebuffer pixels and would otherwise ignore it.
        double s = frameScale * unitK;
        int sx = (int) Math.round(x * s);
        int sw = (int) Math.round(w * s);
        int sh = (int) Math.round(h * s);
        int sy = frameFbHeight - (int) Math.round((y + h) * s);   // flip Y

        RenderSystem.enableScissor(sx, sy, sw, sh);
    }

    // -------------------------------------------------------------------------
    // Uniform helpers — null-safe, no allocation.
    // -------------------------------------------------------------------------

    private static void setUniform1f(ShaderProgram s, String name, float v) {
        GlUniform u = s.getUniform(name);
        if (u != null) u.set(v);
    }

    private static void setUniform2f(ShaderProgram s, String name, float a, float b) {
        GlUniform u = s.getUniform(name);
        if (u != null) u.set(a, b);
    }

    private static void setUniform4f(ShaderProgram s, String name, float a, float b, float c, float d) {
        GlUniform u = s.getUniform(name);
        if (u != null) u.set(a, b, c, d);
    }

    private static void setUniformI(ShaderProgram s, String name, int v) {
        GlUniform u = s.getUniform(name);
        if (u != null) u.set(v);
    }

    /**
     * Sets a vec4 color uniform from a packed ARGB int.
     * Uses {@code Color.rf/gf/bf/af} — pure float arithmetic, no allocation.
     */
    private static void setUniformColor(ShaderProgram s, String name, int color) {
        GlUniform u = s.getUniform(name);
        if (u != null) u.set(Color.rf(color), Color.gf(color), Color.bf(color), Color.af(color));
    }
}
