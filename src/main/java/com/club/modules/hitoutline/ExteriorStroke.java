package com.club.modules.hitoutline;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;

//? if <1.21.5 {
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import org.lwjgl.opengl.GL11;
//?} else {
/*import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
*///?}

/** Position the visible hit mask before Minecraft runs its normal entity outline passes. */
final class ExteriorStroke {
    private ExteriorStroke() {}

    //? if <1.21.5 {
    private static ShaderProgram shader;

    static void register() {
        CoreShaderRegistrationCallback.EVENT.register(ctx -> {
            shader = null;
            try {
                ctx.register(Identifier.of("club", "hit_exterior"), VertexFormats.POSITION, program -> shader = program);
            } catch (Exception e) {
                com.club.ClubMod.LOGGER.warn("[Club] Hit outline unavailable", e);
            }
        });
    }

    static void draw(Framebuffer outline, Framebuffer mask) {
        if (shader == null) return;
        var old = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        try {
            outline.beginWrite(false);
            RenderSystem.disableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.setShaderTexture(0, mask.getColorAttachment());
            RenderSystem.setShader(() -> shader);
            var vertices = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION);
            vertices.vertex(-1, -1, 0);
            vertices.vertex(3, -1, 0);
            vertices.vertex(-1, 3, 0);
            BufferRenderer.drawWithGlobalProgram(vertices.end());
        } finally {
            RenderSystem.setShaderTexture(0, texture);
            RenderSystem.setShader(() -> old);
            if (blend) RenderSystem.enableBlend();
            if (depth) RenderSystem.enableDepthTest();
            net.minecraft.client.MinecraftClient.getInstance().getFramebuffer().beginWrite(false);
        }
    }
    //?} else {
    /*private static final Identifier SHADER = Identifier.of("club", "core/hit_exterior");
    private static final RenderPipeline MASK_PASS = RenderPipeline.builder()
            .withLocation(Identifier.of("club", "pipeline/hit_exterior"))
            .withVertexShader(SHADER)
            .withFragmentShader(SHADER)
            .withSampler("Sampler0")
            .withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES)
            .withoutBlend()
            .withCull(false)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .build();

    static void draw(Framebuffer outline, Framebuffer mask) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        try (var pass = encoder.createRenderPass(() -> "Club exterior hit mask", outline.getColorAttachmentView(), OptionalInt.empty())) {
            pass.setPipeline(MASK_PASS);
    *///?}
    //? if >=1.21.5 && <1.21.11 {
            /*// The 1.21.6/8 command encoder requires slot 0 even for a gl_VertexID triangle.
            pass.setVertexBuffer(0, RenderSystem.getQuadVertexBuffer());
            pass.bindSampler("Sampler0", mask.getColorAttachmentView());*/
    //?}
    //? if >=1.21.11 {
            /*pass.bindTexture("Sampler0", mask.getColorAttachmentView(),
                    RenderSystem.getSamplerCache().get(com.mojang.blaze3d.textures.FilterMode.LINEAR));*/
    //?}
    //? if >=1.21.5 {
            /*pass.draw(0, 3);
        }
    }
    *///?}
}
