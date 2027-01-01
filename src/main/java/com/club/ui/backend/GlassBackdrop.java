package com.club.ui.backend;

import com.club.ClubMod;
import com.club.compat.Mtx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import org.joml.Matrix4fc;

//? if >=1.21.5 {
/*import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import net.minecraft.client.gl.GlBackend;
import net.minecraft.client.texture.GlTexture;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL43;
import java.lang.ref.WeakReference;
*///?}

/** Reuse one colour attachment. Copy just the affected rectangle, plus the filter footprint. */
public final class GlassBackdrop {
    private static Framebuffer copy;
    private static boolean failed;
    //? if >=1.21.5 {
    /*private static WeakReference<DrawContext> fullContext;
    private static WeakReference<GpuTexture> fullSource;
    private static boolean regionDisabled;
    *///?}

    private GlassBackdrop() {}

    public static void release() {
        Framebuffer previous = copy;
        copy = null;
        //? if >=1.21.5 {
        /*fullContext = null;
        fullSource = null;
        regionDisabled = false;
        *///?}
        if (previous != null) previous.delete();
    }

    static void unavailable(Exception error) {
        if (!failed) ClubMod.LOGGER.warn("[Club] Backdrop unavailable, keeping the tinted surface", error);
        failed = true;
    }

    /** Half-open framebuffer bounds, with the origin at the lower left. */
    record Region(int left, int bottom, int right, int top) {
        int width() { return right - left; }
        int height() { return top - bottom; }
    }

    static Region region(int width, int height, Matrix4fc m, float sx, float sy,
                         float x, float y, float w, float h, float blur) {
        // Include the pose's translation during transitions. A rotated quad needs a different footprint.
        if (w <= 0 || h <= 0 || m.m00() <= 0 || m.m11() <= 0 || m.m01() != 0 || m.m10() != 0) return null;
        int pad = 4 + (int) Math.ceil(2 * blur * Math.clamp(height / 540f, .8f, 4f));
        int left = Math.max(0, (int) Math.floor((m.m00() * x + m.m30()) * sx) - pad);
        int right = Math.min(width, (int) Math.ceil((m.m00() * (x + w) + m.m30()) * sx) + pad);
        int top = Math.min(height, height - (int) Math.floor((m.m11() * y + m.m31()) * sy) + pad);
        int bottom = Math.max(0, height - (int) Math.ceil((m.m11() * (y + h) + m.m31()) * sy) - pad);
        return left < right && bottom < top ? new Region(left, bottom, right, top) : null;
    }

    static Framebuffer capture(DrawContext ctx, float x, float y, float w, float h, float blur) {
        if (failed || w <= 0 || h <= 0 || !com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) return null;
        var client = MinecraftClient.getInstance();
        var scene = client.getFramebuffer();
        if (scene == null || client.world == null) return null;
        int width = scene.textureWidth, height = scene.textureHeight;
        if (width <= 0 || height <= 0) return null;
        // GUI extents round up. Use the actual projection scale so that a partial last
        // GUI unit cannot leave a strip of the previous frame in the filter footprint.
        var window = client.getWindow();
        float sx = (float) window.getScaleFactor() * width / Math.max(1, window.getFramebufferWidth());
        float sy = (float) window.getScaleFactor() * height / Math.max(1, window.getFramebufferHeight());
        Region area = region(width, height, Mtx.model(ctx), sx, sy, x, y, w, h, blur);
        if (area == null) return null;
        try {
            boolean resize = copy != null && (copy.textureWidth != width || copy.textureHeight != height);
            //? if <1.21.5 {
            int left = area.left, right = area.right, bottom = area.bottom, top = area.top;
            int draw = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            if (draw != scene.fbo) return null;
            int read = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING);
            boolean clipped = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
            try {
                if (clipped) org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
                if (resize) release();
                if (copy == null) {
                    copy = new SimpleFramebuffer(width, height, false, false);
                    copy.setTexFilter(org.lwjgl.opengl.GL11.GL_LINEAR);
                }
                org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, scene.fbo);
                org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, copy.fbo);
                org.lwjgl.opengl.GL30.glBlitFramebuffer(left, bottom, right, top, left, bottom, right, top,
                        org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT, org.lwjgl.opengl.GL11.GL_NEAREST);
            } finally {
                org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, draw);
                org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, read);
                if (clipped) org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_SCISSOR_TEST);
            }
            //?} else {
            /*if (resize) release();
            if (copy == null) {
                copy = new SimpleFramebuffer("Club glass", width, height, false);*/
            //?}
            //? if >=1.21.5 && <1.21.11 {
                /*copy.setFilter(com.mojang.blaze3d.textures.FilterMode.LINEAR);*/
            //?}
            //? if >=1.21.5 {
            /*}
            var source = scene.getColorAttachment();
            var target = copy.getColorAttachment();
            if (source == null || target == null || source.isClosed() || target.isClosed()) return null;
            if (fullContext != null && fullContext.refersTo(ctx) && fullSource.refersTo(source)) return copy;
            if (!copyRegion(source, target, area)) {
                // In 1.21.6, .8 and .11 the encoder checks offsets + sizes but passes sizes as
                // absolute end coordinates to glBlitFramebuffer. The two agree only at (0, 0).
                // Vanilla creates a new DrawContext per GUI frame. Share this snapshot within it.
                RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                        source, target, 0, 0, 0, 0, 0, width, height);
                fullSource = new WeakReference<>(source);
                fullContext = new WeakReference<>(ctx);
            }
            *///?}
            return copy;
        } catch (Exception e) {
            unavailable(e);
            return null;
        }
    }

    //? if >=1.21.5 {
    /*private static boolean copyRegion(GpuTexture source, GpuTexture target, Region area) {
        if (regionDisabled || !(RenderSystem.getDevice() instanceof GlBackend)
                || !(source instanceof GlTexture src) || !(target instanceof GlTexture dst)
                || !plainColor(src) || !plainColor(dst) || src.getGlId() == dst.getGlId()
                || src.getWidth(0) != dst.getWidth(0) || src.getHeight(0) != dst.getHeight(0)
                || area.right > src.getWidth(0) || area.top > src.getHeight(0)) return false;
        try {
            var caps = GL.getCapabilities();
            if (!caps.OpenGL43 && !caps.GL_ARB_copy_image) return false;
            // Both core and ARB expose glCopyImageSubData. It takes extents and changes no GL bindings.
            GL43.glCopyImageSubData(src.getGlId(), GL11.GL_TEXTURE_2D, 0, area.left, area.bottom, 0,
                    dst.getGlId(), GL11.GL_TEXTURE_2D, 0, area.left, area.bottom, 0,
                    area.width(), area.height(), 1);
            int error = GL11.glGetError();
            if (error == GL11.GL_NO_ERROR) return true;
            ClubMod.LOGGER.warn("[Club] Glass copy returned GL error {}, using a full snapshot", error);
        } catch (RuntimeException error) {
            ClubMod.LOGGER.warn("[Club] Glass region unavailable, using a full snapshot", error);
        }
        regionDisabled = true;
        return false;
    }

    private static boolean plainColor(GlTexture texture) {
        return texture.getGlId() != 0 && texture.getDepthOrLayers() == 1
                && (texture.usage() & GpuTexture.USAGE_CUBEMAP_COMPATIBLE) == 0
                && texture.getFormat() == TextureFormat.RGBA8;
    }
    *///?}
}
