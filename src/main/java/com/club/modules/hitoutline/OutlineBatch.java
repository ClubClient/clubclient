package com.club.modules.hitoutline;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.BufferAllocator;

/**
 * Keep the marked silhouettes separate. Vanilla can batch the same texture for a
 * regular glowing player, whose outline must stay completely independent.
 */
public final class OutlineBatch {
    private static boolean drawing;
    private static SimpleFramebuffer mask;
    private record Layer(RenderLayer outline, RenderLayer source) {}
    private final Map<Layer, Mesh> pending = new LinkedHashMap<>();

    private static final class Mesh {
        final BufferAllocator memory = new BufferAllocator(4096);
        final BufferBuilder vertices;

        Mesh(RenderLayer layer) {
            vertices = new BufferBuilder(memory, layer.getDrawMode(), layer.getVertexFormat());
        }
    }

    public VertexConsumer vertices(RenderLayer layer, RenderLayer source) {
        return pending.computeIfAbsent(new Layer(layer, source), key -> new Mesh(key.outline())).vertices;
    }

    public static boolean drawing() { return drawing; }
    public static Framebuffer mask() { return mask; }

    public static void release() {
        if (mask != null) mask.delete();
        mask = null;
    }

    private static void prepare(Framebuffer scene) {
        int width = scene.textureWidth, height = scene.textureHeight;
        if (mask != null && (mask.textureWidth != width || mask.textureHeight != height)) release();
        //? if <1.21.5 {
        if (mask == null) {
            mask = new SimpleFramebuffer(width, height, true, false);
            mask.setTexFilter(org.lwjgl.opengl.GL11.GL_LINEAR);
            mask.setClearColor(0, 0, 0, 0);
        }
        mask.clear(false);
        mask.copyDepthFrom(scene);
        scene.beginWrite(false);
        //?} else {
        /*if (mask == null) {
            mask = new SimpleFramebuffer("Club hit mask", width, height, false);*/
        //?}
        //? if >=1.21.5 && <1.21.11 {
            /*mask.setFilter(com.mojang.blaze3d.textures.FilterMode.LINEAR);*/
        //?}
        //? if >=1.21.5 {
        /*}
        com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder()
                .clearColorTexture(mask.getColorAttachment(), 0);
        *///?}
    }

    public void flush() {
        if (pending.isEmpty()) return;
        var client = MinecraftClient.getInstance();
        try {
            var scene = client.getFramebuffer();
            var outline = client.worldRenderer.getEntityOutlinesFramebuffer();
            if (scene == null || !scene.useDepthAttachment || scene.textureWidth <= 0 || scene.textureHeight <= 0
                    || outline == null || outline.textureWidth != scene.textureWidth
                    || outline.textureHeight != scene.textureHeight) return;
            //? if >=1.21.5 {
            /*if (scene.getDepthAttachmentView() == null || outline.getColorAttachmentView() == null) return;*/
            //?}
            prepare(scene);
            drawing = true;
            for (var entry : pending.entrySet()) {
                var buffer = entry.getValue().vertices.endNullable();
                if (buffer == null) continue;
                var layer = entry.getKey();
                if ((Object) layer.source() instanceof HitLayer source) source.club$drawLayered(layer.outline(), buffer);
                else layer.outline().draw(buffer);
            }
            drawing = false;
            ExteriorStroke.draw(outline, mask);
        } finally {
            drawing = false;
            for (Mesh mesh : pending.values()) mesh.memory.close();
            pending.clear();
        }
    }
}
