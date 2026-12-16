package com.club.ui.backend;

import com.club.modules.perf.DrawBoxes;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

import java.util.function.Supplier;

/** Batches HUD sprites on the legacy render path. Each queued quad uses the pose and atlas of its owner. */
public final class IconBatch {
    private IconBatch() {}

    private static final int MAX = 256;
    private static final float[] q = new float[MAX * 8];   // x0,y0,x1,y1,u0,v0,u1,v1 — pose space
    private static final int[] col = new int[MAX];         // packed ARGB
    private static int n;
    private static Identifier atlas;

    private static final Supplier<ShaderProgram> SHADER = () -> UiShaders.ICON;

    // Fail-safe barrier — mirrors ModernText.broken / ModernBackend.broken. A driver that refuses this
    // draw would refuse it again next frame: latch it, so the batch is demoted once instead of throwing
    // (and logging) sixty times a second. Unlike those two, this one does NOT demote the UI to LEGACY —
    // the caller (PixelIcons) falls back to its per-sprite path, which draws the same icons in more draw
    // calls. A dead batch costs frames, never pixels.
    private static boolean broken;

    /** GL draws this batch has issued since the counter was last read. One per flush, not one per icon. */
    public static int DRAWS;

    /** True when the batch can be used at all; a missing shader — or a draw the driver refused — falls the
     *  caller back to the old per-sprite path. */
    public static boolean ready() { return !broken && UiShaders.iconReady(); }

    /**
     * Queue one icon. Corners are in the caller's local space and are pre-transformed by {@code mat} here,
     * exactly as the text batch does — a later matrix change must not be able to move a queued sprite.
     * {@code argb} contains the sprite modulation color and alpha.
     */
    public static void quad(Identifier tex, Matrix4f mat,
                            float x0, float y0, float x1, float y1,
                            float u0, float v0, float u1, float v1, int argb) {
        if (atlas != null && !atlas.equals(tex)) flush();   // a second atlas is a second draw, not a bug
        if (n >= MAX) flush();
        atlas = tex;

        float m00 = mat.m00(), m10 = mat.m10(), m30 = mat.m30();
        float m01 = mat.m01(), m11 = mat.m11(), m31 = mat.m31();
        int o = n * 8;
        q[o]     = m00 * x0 + m10 * y0 + m30;
        q[o + 1] = m01 * x0 + m11 * y0 + m31;
        q[o + 2] = m00 * x1 + m10 * y1 + m30;
        q[o + 3] = m01 * x1 + m11 * y1 + m31;
        q[o + 4] = u0; q[o + 5] = v0; q[o + 6] = u1; q[o + 7] = v1;
        col[n] = argb;
        n++;

        DrawBoxes.add(DrawBoxes.ICON, q[o], q[o + 1], q[o + 2], q[o + 3]);
    }

    /** Submit every queued icon in one draw. Safe any time; a no-op when nothing is queued. */
    public static void flush() {
        if (n == 0 || atlas == null || broken) { n = 0; atlas = null; return; }
        int count = n;
        n = 0;
        Identifier tex = atlas;
        atlas = null;
        try {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.setShader(SHADER);
            RenderSystem.setShaderTexture(0, tex);

            BufferBuilder bb = Tessellator.getInstance().begin(
                    VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            for (int i = 0; i < count; i++) {
                int o = i * 8;
                float x0 = q[o], y0 = q[o + 1], x1 = q[o + 2], y1 = q[o + 3];
                float u0 = q[o + 4], v0 = q[o + 5], u1 = q[o + 6], v1 = q[o + 7];
                int c = col[i];
                int r = (c >>> 16) & 0xFF, g = (c >>> 8) & 0xFF, b = c & 0xFF, a = (c >>> 24) & 0xFF;
                bb.vertex(x0, y0, 0f).texture(u0, v0).color(r, g, b, a);
                bb.vertex(x0, y1, 0f).texture(u0, v1).color(r, g, b, a);
                bb.vertex(x1, y1, 0f).texture(u1, v1).color(r, g, b, a);
                bb.vertex(x1, y0, 0f).texture(u1, v0).color(r, g, b, a);
            }
            BufferRenderer.drawWithGlobalProgram(bb.end());
            RenderSystem.enableCull();
            DRAWS++;
        } catch (Exception e) {
            broken = true;
            System.err.println("[club.ui] batched icons unavailable -> per-sprite icons: " + e);
        }
    }
}
