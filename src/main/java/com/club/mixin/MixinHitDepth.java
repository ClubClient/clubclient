package com.club.mixin;

import com.club.modules.hitoutline.OutlineBatch;
import net.minecraft.client.render.RenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

//? if <1.21.5 {
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.render.BuiltBuffer;
import org.lwjgl.opengl.GL11;

//?} else {
/*import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.MinecraftClient;
*///?}

//? if >=1.21.5 && <1.21.11 {
/*@Mixin(targets = "net.minecraft.client.render.RenderLayer$MultiPhase")
*///?} else {
@Mixin(RenderLayer.class)
//?}
abstract class MixinHitDepth {
    //? if <1.21.5 {
    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/BufferRenderer;drawWithGlobalProgram(Lnet/minecraft/client/render/BuiltBuffer;)V"))
    private void club$drawVisible(BuiltBuffer buffer, Operation<Void> draw) {
        if (!OutlineBatch.drawing()) {
            draw.call(buffer);
            return;
        }
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean write = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int func = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean offset = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        float factor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        float units = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        OutlineBatch.mask().beginWrite(false);
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(0f, -2f);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        try {
            draw.call(buffer);
        } finally {
            net.minecraft.client.MinecraftClient.getInstance().getFramebuffer().beginWrite(false);
            RenderSystem.polygonOffset(factor, units);
            if (!offset) RenderSystem.disablePolygonOffset();
            RenderSystem.depthMask(write);
            RenderSystem.depthFunc(func);
            if (!depth) RenderSystem.disableDepthTest();
        }
    }
    //?} else {
    /*    // Read scene depth while writing only the silhouette texture.
    @ModifyArg(method = "draw", index = 1, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/mojang/blaze3d/systems/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalInt;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;"))
    private GpuTextureView club$maskColor(GpuTextureView color) {
        return OutlineBatch.drawing() ? OutlineBatch.mask().getColorAttachmentView() : color;
    }

    @ModifyArg(method = "draw", index = 3, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/mojang/blaze3d/systems/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalInt;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;"))
    private GpuTextureView club$sceneDepth(GpuTextureView depth) {
        return OutlineBatch.drawing() ? MinecraftClient.getInstance().getFramebuffer().getDepthAttachmentView() : depth;
    }

    @ModifyArg(method = "draw", index = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/mojang/blaze3d/systems/RenderPass;setPipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;)V"))
    private RenderPipeline club$depthTest(RenderPipeline original) {
        return OutlineBatch.drawing() ? com.club.modules.hitoutline.HitPipelines.depthTested(original) : original;
    }
    *///?}
}
