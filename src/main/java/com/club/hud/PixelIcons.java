package com.club.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Draws game and resource-pack sprites at HUD scale. The legacy backend can batch them in an atlas. */
public final class PixelIcons {
    private PixelIcons() {}

    private record Baked(Identifier tex, float cx, float cy, int width, int height, float u0, float v0, float u1, float v1) {}

    private static DrawContext dc;
    private static final Map<Identifier, Baked> baked = new HashMap<>();
    private static final Set<Identifier> failed = new HashSet<>();

    /**
     * A/B SEAM (harness only). Off, every icon takes the ORIGINAL per-sprite DrawContext path, unchanged —
     * not "the batch with one quad in it", which would prove nothing. Toggled inside one session, because
     * comparing two runs is the mistake this workstream exists to stop. Production leaves it on.
     */
    public static volatile boolean batchEnabled = true;

    // ---- the shared atlas ---------------------------------------------------
    // Every sprite used to carry its own texture, so every sprite forced its own bind and its own draw.
    // They are blitted into one image instead, with a transparent 1px gutter (NEAREST sampling must never
    // be able to reach a neighbour's texel). A shelf packer, because icons are small and few.
    private static final int ATLAS = 512, PAD = 1;
    private static NativeImage atlasImg;
    private static NativeImageBackedTexture atlasTex;
    private static Identifier atlasId;
    private static int shelfX, shelfY, shelfH;

    /** Icons drawn since the last reset. Each one is a REAL GL draw the V2 backend never sees: it goes out
     *  through vanilla's immediate path, and every icon carries its own texture, so every icon forces its
     *  own RenderLayer and its own flush. The profiler counted only the backend's batches and therefore
     *  under-reported the HUD's draw calls by exactly this many (Stage 64). Reset per frame by HudManager. */
    public static int DRAWS;

    /** The current frame's DrawContext (HudManager / HudEditorScreen, right after Ui.beginFrame). */
    public static void set(DrawContext c) { dc = c; }

    /** Resource reload → drop every cached sprite so pack-switched textures rebake lazily. */
    public static void reload() {
        var tm = MinecraftClient.getInstance().getTextureManager();
        for (Baked b : baked.values()) tm.destroyTexture(b.tex());
        baked.clear(); failed.clear();
        if (atlasId != null) tm.destroyTexture(atlasId);
        atlasImg = null; atlasTex = null; atlasId = null;
        shelfX = shelfY = shelfH = 0;
    }

    /**
     * Places a sprite in the shared atlas and returns its UV rect, or null if it will not fit (a huge
     * HD-pack sprite, or simply too many icons). A null here is not a failure — the caller keeps the
     * per-sprite path for that icon, and it costs exactly what it cost before.
     */
    private static float[] pack(NativeImage img) {
        int w = img.getWidth(), h = img.getHeight();
        if (w > ATLAS || h > ATLAS) return null;
        if (atlasImg == null) {
            atlasImg = new NativeImage(ATLAS, ATLAS, true);
            for (int y = 0; y < ATLAS; y++) for (int x = 0; x < ATLAS; x++) com.club.compat.Img.setAbgr(atlasImg, x, y, 0);
            // NEAREST, like the per-sprite textures — pixel art stays crisp. The constructor's debug label
            // (1.21.5) and the death of setFilter (1.21.11) both live behind Tex.
            atlasTex = com.club.compat.Tex.nearest(() -> "club/pixel-atlas", atlasImg);
            atlasId = Identifier.of("club", "pixel/atlas");
            MinecraftClient.getInstance().getTextureManager().registerTexture(atlasId, atlasTex);
            shelfX = shelfY = shelfH = 0;
        }
        if (shelfX + w > ATLAS) { shelfX = 0; shelfY += shelfH + PAD; shelfH = 0; }   // next shelf
        if (shelfY + h > ATLAS) return null;                                          // atlas full
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                com.club.compat.Img.setAbgr(atlasImg, shelfX + x, shelfY + y, com.club.compat.Img.abgr(img, x, y));
        float[] uv = { shelfX / (float) ATLAS, shelfY / (float) ATLAS,
                       (shelfX + w) / (float) ATLAS, (shelfY + h) / (float) ATLAS };
        shelfX += w + PAD;
        shelfH = Math.max(shelfH, h);
        atlasTex.upload();
        return uv;
    }

    /** Draw a square texture, or return false so the caller can show a text fallback. */
    public static boolean draw(Identifier src, float x, float y, float sizePx, int srcSize, float alpha) {
        boolean prof = com.club.modules.perf.HudProfiler.armed();
        long t0 = prof ? System.nanoTime() : 0L;
        try {
            return draw0(src, x, y, sizePx, srcSize, alpha);
        } finally {
            if (prof) com.club.modules.perf.HudProfiler.addIconNs(System.nanoTime() - t0);
        }
    }

    private static boolean draw0(Identifier src, float x, float y, float sizePx, int srcSize, float alpha) {
        if (dc == null || alpha <= 0f || failed.contains(src)) return false;
        Baked bk = baked.get(src);
        if (bk == null) {
            bk = bake(src);
            if (bk == null) { failed.add(src); return false; }
            baked.put(src, bk);
        }
        float k = sizePx / srcSize;
        // land the ART's center on the box center — sprites pad their square unevenly
        float ox = x + (0.5f - bk.cx()) * sizePx;
        float oy = y + (0.5f - bk.cy()) * sizePx;

        //? if <1.21.5 {
        if (batchEnabled && bk.u1() > 0f && com.club.ui.backend.IconBatch.ready()) {
            int argb = (Math.round(alpha * 255f) << 24) | 0xFFFFFF;
            com.club.ui.backend.IconBatch.quad(atlasId, com.club.compat.Mtx.model(dc),
                    ox, oy, ox + srcSize * k, oy + srcSize * k,
                    bk.u0(), bk.v0(), bk.u1(), bk.v1(), argb);
            return true;
        }
        //?}

        com.club.compat.Mtx.push(dc);
        try {
            com.club.compat.Mtx.translate(dc, ox, oy);
            com.club.compat.Mtx.scale(dc, k);
            //? if <1.21.5 {
            RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
            try {
                dc.drawTexture(bk.tex(), 0, 0, srcSize, srcSize, 0f, 0f, bk.width(), bk.height(), bk.width(), bk.height());
            } finally {
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            }
            //?} else {
            /*int argb = (Math.round(alpha * 255f) << 24) | 0xFFFFFF;
            dc.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, bk.tex(), 0, 0, 0f, 0f,
                    srcSize, srcSize, bk.width(), bk.height(), bk.width(), bk.height(), argb);*/
            //?}
        } finally {
            com.club.compat.Mtx.pop(dc);
        }
        DRAWS++;
        var mat = com.club.compat.Mtx.model(dc);
        com.club.modules.perf.DrawBoxes.add(com.club.modules.perf.DrawBoxes.ICON,
                mat.m00() * ox + mat.m10() * oy + mat.m30(), mat.m01() * ox + mat.m11() * oy + mat.m31(),
                mat.m00() * (ox + srcSize * k) + mat.m10() * (oy + srcSize * k) + mat.m30(),
                mat.m01() * (ox + srcSize * k) + mat.m11() * (oy + srcSize * k) + mat.m31());
        return true;
    }

    private static Baked bake(Identifier src) {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            var res = mc.getResourceManager().getResource(src);
            if (res.isEmpty()) return null;
            NativeImage img;
            try (var in = res.get().getInputStream()) { img = NativeImage.read(in); }
            boolean registered = false;
            try {
                int w = img.getWidth(), h = img.getHeight();
                int minX = w, minY = h, maxX = -1, maxY = -1;
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        if ((com.club.compat.Img.abgr(img, x, y) >>> 24) < 96) continue;
                        minX = Math.min(x, minX);
                        minY = Math.min(y, minY);
                        maxX = Math.max(x, maxX);
                        maxY = Math.max(y, maxY);
                    }
                }
                if (maxX < 0) return null;
                // Packs can use a higher resolution for the same nominal sprite.
                float[] uv = pack(img);
                NativeImageBackedTexture tex = com.club.compat.Tex.nearest(() -> "club/pixel-sprite", img);
                Identifier id = Identifier.of("club", "pixel/" + src.getNamespace() + "/" + src.getPath());
                mc.getTextureManager().registerTexture(id, tex);
                registered = true;
                return new Baked(id, (minX + maxX + 1) / (2f * w), (minY + maxY + 1) / (2f * h), w, h,
                        uv == null ? 0f : uv[0], uv == null ? 0f : uv[1],
                        uv == null ? 0f : uv[2], uv == null ? 0f : uv[3]);
            } finally {
                if (!registered) img.close();
            }
        } catch (Exception e) {
            return null;
        }
    }
}
